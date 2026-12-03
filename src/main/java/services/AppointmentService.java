package services;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

import database.DatabaseGateway;
import database.rows.AppointmentRow;
import database.rows.CalendarAppointmentRow;
import domain.Appointment;
import domain.AppointmentStatus;
import domain.Availability;
import domain.ReferralType;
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

    //saves appointment to db
    public void save(Appointment a) throws SQLException {
        db.begin();
        try{
            insert(a);
            db.commit();
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        }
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
}