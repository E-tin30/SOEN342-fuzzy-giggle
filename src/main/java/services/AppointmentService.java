package services;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import database.DatabaseGateway;
import database.rows.AppointmentRow;
import database.rows.CalendarAppointmentRow;
import domain.Appointment;
import domain.AppointmentStatus;
import domain.Availability;
import domain.Professional;
import domain.Referral;
import domain.ReferralType;
import domain.Resource;
import domain.Service;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class AppointmentService {
    private final DatabaseGateway db;
    private final AvailabilityService availabilityService;

    // books the slot and saves the appointment in one transaction: both happen or neither does
    public Availability bookAndSave(Availability slot, Appointment a) throws SQLException {
        db.begin();
        try {
            availabilityService.bookSlotInDb(slot, a.getStart(), a.getEnd());
            insert(a);
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        }
        return availabilityService.bookSlotInMemory(slot, a.getStart(), a.getEnd());
    }

    public void updateAppointment(Appointment appointment, AppointmentStatus status, String additionalNotes) throws SQLException {
        if (status == AppointmentStatus.CANCELLED || appointment.getStatus() == AppointmentStatus.CANCELLED) {
            throw new IllegalStateException("Use the cancellation operation for cancelled appointments.");
        }
        if (!db.updateAppointment(appointment.getId(), status.name(), additionalNotes)) {
            throw new IllegalStateException("Appointment does not exist.");
        }
        appointment.setStatus(status);
        appointment.setAdditionalNotes(additionalNotes);
    }

    public List<AppointmentRow> getAllAppointments() throws SQLException {
        return db.findAllAppointments();
    }

    // helpers
    private void insert(Appointment a) throws SQLException {
        Integer referralId = a.getReferral() == null
                ? null
                : a.getReferral().getId();
        int id = db.addAppointment(a.getProfessional().getId(), a.getPatient().getId(), a.getService().getName(), referralId, a.getClinic().getId(), a.getDate(), a.getStart(), a.getEnd(), a.getStatus().toString(), a.getAdditionalNotes());
        if (id == -1) {
            throw new SQLException("Could not save the appointment");
        }
        a.setId(id);
    }

    public List<CalendarAppointmentRow> findAppointmentsOfProfessionalForCalendarFrom(int professionalId, LocalDate from) throws SQLException {
        return db.findAppointmentsOfProfessionalForCalendarFrom(professionalId, from);
    }

    public List<CalendarAppointmentRow> findAppointmentsOfPatientForCalendarFrom(int patientId, LocalDate from) throws SQLException{
        return db.findAppointmentsOfPatientForCalendarFrom(patientId, from);
    }

    public List<CalendarAppointmentRow> findAppointmentsOfReferralTypeForCalendarFrom(ReferralType referralType, LocalDate from) throws SQLException {
        return db.findAppointmentsOfReferralTypeForCalendarFrom(referralType, from);
    }

    public void cancelAppointment(Appointment appointment) throws SQLException {
        if (appointment.getStatus() == AppointmentStatus.CANCELLED) {
            return;
        }

        Availability bookedSlot = appointment.getProfessional().getAvailabilities().stream()
                .filter(slot ->
                        slot.isBooked()
                        && slot.getDate().equals(appointment.getDate())
                        && slot.getStart().equals(appointment.getStart())
                        && slot.getEnd().equals(appointment.getEnd())
                        && slot.getAppointments().contains(appointment))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Booked availability could not be found."));

        db.begin();

        try {
            if (!db.updateAppointment(appointment.getId(), AppointmentStatus.CANCELLED.name(), appointment.getAdditionalNotes())) {
                throw new IllegalStateException("Appointment does not exist.");
            }
            availabilityService.releaseSlotInDb(bookedSlot);
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        }

        appointment.cancelAppointment();

        availabilityService.releaseSlotInMemory(bookedSlot, appointment);
    }

    public boolean areResourcesAvailable(List<Resource> resources, LocalDate date, LocalTime start, int durationInMinutes) {
        try {
            return db.areResourcesAvailable(resources, date, start, durationInMinutes);
        } catch(SQLException e) {
            return false;
        }
    }
    private Availability findBookedSlot(Appointment appointment) {
        return appointment.getProfessional()
                .getAvailabilities()
                .stream()
                .filter(slot ->
                        slot.isBooked()
                        && slot.getDate().equals(appointment.getDate())
                        && slot.getStart().equals(appointment.getStart())
                        && slot.getEnd().equals(appointment.getEnd())
                        && slot.getAppointments().size() == 1
                        && slot.getAppointments().contains(appointment))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Booked availability could not be found."));
    }
    private List<Availability> getEligibleReschedulingSlots(Appointment appointment,Availability oldSlot) {
        return appointment.getProfessional()
                .getAvailabilities()
                .stream()
                .filter(slot ->
                        slot == oldSlot
                        || (!slot.isBooked()
                        && slot.getAppointments().isEmpty()))
                .sorted(Comparator.comparing(Availability::getDate).thenComparing(Availability::getStart))
                .toList();
    }

    public List<Availability> getReschedulingAvailabilities(Appointment appointment) {
        if (appointment == null || !appointment.canReschedule()) {
            throw new IllegalStateException("This appointment cannot be rescheduled.");
        }
        Availability oldSlot = findBookedSlot(appointment);
        List<Availability> eligible = getEligibleReschedulingSlots(appointment, oldSlot);
        List<Availability> windows = new ArrayList<>();
        for (Availability slot : eligible) {
            Availability previous = windows.isEmpty()
                    ? null
                    : windows.get(windows.size() - 1);
            //Merge consecutive eligible availability blocks.
            if (previous != null && previous.getDate().equals(slot.getDate()) && previous.getEnd().equals(slot.getStart())) {
                previous.setEnd(slot.getEnd());
            } else {
                windows.add(new Availability(
                        slot.getProfessional(),
                        slot.getDate(),
                        slot.getStart(),
                        slot.getEnd()));
            }
        }

        return windows.stream()
                .filter(slot -> slot.firstFit(appointment.getDurationMinutes()) != null)
                .toList();
    }
    private void saveRescheduledSlot(Availability slot) throws SQLException {
        if (!db.addAvailability(slot.getProfessional().getId(), slot.getDate(), slot.getStart(), slot.getEnd(), slot.isBooked())) {
            throw new SQLException("Could not save the rescheduled availability.");
        }
    }

    public void rescheduleAppointment(Appointment appointment, LocalDate newDate,LocalTime newStart) throws SQLException {
        //1.Validate the appointment.
        if (appointment == null || !appointment.canReschedule()) {
            throw new IllegalStateException("This appointment cannot be rescheduled.");
        }
        if (newDate == null || newStart == null) {
            throw new IllegalArgumentException("The new date and start time are required.");
        }
        if (newDate.equals(appointment.getDate()) && newStart.equals(appointment.getStart())) {
            throw new IllegalArgumentException("The appointment already has this schedule.");
        }
        int duration = appointment.getDurationMinutes();
        LocalTime newEnd = newStart.plusMinutes(duration);
        if (duration <= 0 || !newEnd.isAfter(newStart)) {
            throw new IllegalArgumentException("The appointment must end after its start time.");
        }
        Professional professional = appointment.getProfessional();
        Service service = appointment.getService();
        if (!professional.offersService(service)) {
            throw new IllegalStateException("The professional no longer offers this service.");
        }
        //2.Validate the referral, if one is required.
        if (service.requiresReferral()) {
            Referral referral = appointment.getReferral();
            if (referral == null || !referral.isEligibleFor(professional, service)) {
                throw new IllegalStateException("The referral is no longer eligible.");
            }
        }
        //3.Verify the requested appointment fits.
        boolean fits = getReschedulingAvailabilities(appointment)
                .stream()
                .anyMatch(slot ->
                        slot.getDate().equals(newDate)
                        && slot.canFit(newStart, duration));
        if (!fits) {
            throw new IllegalArgumentException("The requested time is not available.");
        }
        Availability oldSlot = findBookedSlot(appointment);
        //4.Identify the affected availability blocks.
        List<Availability> affected =
                getEligibleReschedulingSlots(
                        appointment, oldSlot)
                        .stream()
                        .filter(slot ->
                                slot.getDate().equals(newDate)
                                && slot.getStart().isBefore(newEnd)
                                && slot.getEnd().isAfter(newStart))
                        .toList();
        if (affected.isEmpty()) {
            throw new IllegalStateException("No matching availability blocks were found.");
        }
        LocalTime blockStart = affected.get(0).getStart();
        LocalTime blockEnd = affected.get(affected.size() - 1).getEnd();
        //5. Construct the replacement availability blocks.
        List<Availability> replacement = new ArrayList<>();
        Availability newBookedSlot = new Availability(professional, newDate, newStart, newEnd, true);
        replacement.add(newBookedSlot);
        if (blockStart.isBefore(newStart)) { //Preserve free time before the new appointment.
            replacement.add(new Availability(professional, newDate, blockStart, newStart, false));
        }
        if (blockEnd.isAfter(newEnd)) {//Preserve free time after the new appointment.
            replacement.add(new Availability(professional, newDate, newEnd, blockEnd, false));
        }
        boolean oldSlotAffected = affected.contains(oldSlot);
        //6. Begin the database transaction.
        db.begin();
        try {
            if (db.hasProfessionalConflict(professional.getId(), newDate, newStart, newEnd, appointment.getId())) { //Check professional double-booking.
                throw new IllegalStateException("The professional is already booked.");
            }
            if (!db.areResourcesAvailable(service.getRequiredResources(), newDate, newStart, duration, appointment.getId())) { //Check resource double-booking.
                throw new IllegalStateException("A required resource is already booked.");
            }
            if (!oldSlotAffected) { //Release the old slot if it is not being replaced.
                availabilityService.releaseSlotInDb(oldSlot);
            }
            for (Availability slot : affected) { //Remove affected availability blocks.
                if (!db.removeAvailabilityForReschedule(slot)) {
                    throw new IllegalStateException( "An availability has changed.");
                }
            }
            for (Availability slot : replacement) { //Save the replacement availability blocks.
                saveRescheduledSlot(slot);
            }
            if (!db.updateAppointmentSchedule(appointment.getId(), newDate, newStart,newEnd)) {//Update the existing appointment.
                throw new SQLException("Could not update the appointment schedule.");
            }
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        }
        //7. Synchronize the in-memory model after database success.
        if (!oldSlotAffected) {
            availabilityService.releaseSlotInMemory(oldSlot, appointment);
        } else {
            oldSlot.getAppointments().remove(appointment);
        }
        for (Availability slot : affected) {
            professional.removeAvailability(slot);
        }
        for (Availability slot : replacement) {
            professional.addAvailability(slot);
        }
        appointment.reschedule(newDate, newStart);
        newBookedSlot.getAppointments().add(appointment);
    }
}