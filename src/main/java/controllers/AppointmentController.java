package controllers;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import database.rows.CalendarAppointmentRow;
import domain.ActivityLog;
import domain.Appointment;
import domain.AppointmentStatus;
import domain.Availability;
import domain.Clinic;
import domain.Patient;
import domain.PatientSearchSpecification;
import domain.Professional;
import domain.Referral;
import domain.ReferralStatus;
import domain.ReferralType;
import domain.Service;
import lombok.RequiredArgsConstructor;
import services.AppointmentService;
import utils.ConsolePrinter;

@RequiredArgsConstructor
public class AppointmentController {
    private final Clinic clinic;
    private final ActivityLog activityLog;
    private Patient currentPatient;
    private Service currentService;
    private Referral currentReferral;
    private final AppointmentService appointmentService;

    // forward to clinic
    public List<Patient> findPatient(PatientSearchSpecification spec){
        return clinic.findPatient(spec);
    }

    // set currentPatient
    public void selectPatient(Patient patient){
        this.currentPatient = patient;
        this.currentService = null;
        this.currentReferral = null;
    }

    public List<Appointment> getAppointments() { //Returns an immutable list of the clinic's appointments
        return List.copyOf(clinic.getAppointments());
    }


    public List<Availability> requestNewAppointment(Service service){
        // check if clinic offers that service
        if(!clinic.offersService(service)){
            throw new ServiceNotOfferedException("Service is not offered at this clinic");
        }
        this.currentService = service;
        this.currentReferral = null;

        if(service.requiresReferral()){
            throw new ReferralRequiredException("This service requires a referral");
        }
        return clinic.searchAvailability(service, null, null);
    }

    //set referral for current service
    public List<Availability> provideReferral(Referral referral) {
        if (currentService == null) {
            throw new IllegalStateException("Request an appointment first");
        }
        this.currentReferral = null;
        if (referral == null) {
            throw new IllegalArgumentException("Referral can't be null");
        }
        if (!currentService.requiresReferral()) {
            throw new IllegalArgumentException("This service doesn't require a referral");
        }
        if (currentPatient == null || referral.getPatient() != currentPatient) {
            throw new IllegalArgumentException("Referral does not belong to the selected patient");
        }
        if (referral.getId() <= 0 || !currentPatient.getReferrals().contains(referral)) {
            throw new IllegalArgumentException("Referral must be registered in the system");
        }
        if (referral.getStatus() != ReferralStatus.ACTIVE) {
            throw new IllegalArgumentException("This referral is no longer active");
        }
        boolean eligible = clinic.getProfessionals().stream().anyMatch(professional -> referral.isEligibleFor(professional, currentService));
        if (!eligible) {
            throw new IllegalArgumentException("This referral does not match the requested service");
        }
        this.currentReferral = referral;
        return clinic.searchAvailability(currentService, null, null).stream().filter(availability -> referral.isEligibleFor(availability.getProfessional(), currentService)).toList();
    }

    // select availability
    public Appointment select(Availability availability, LocalTime start){
        if(availability == null || start == null){
            throw new IllegalArgumentException("Availability and start time can't be null");
        }
        if(currentPatient == null){
            throw new IllegalStateException("No patient selected");
        }
        if(currentService == null){
            throw new IllegalStateException("No service selected");
        }
        if(currentService.requiresReferral() && currentReferral == null){
            throw new ReferralRequiredException("This service requires a referral");
        }
        if (!availability.getProfessional().offersService(currentService)) {
            throw new IllegalArgumentException("This professional does not offer the requested service");
        }
        if (currentService.requiresReferral() && !currentReferral.isEligibleFor(availability.getProfessional(), currentService)) {
            throw new IllegalArgumentException("This appointment does not satisfy the referral requirements");
        }
        if (availability.isBooked() || !availability.getProfessional().getAvailabilities().contains(availability)) {
            throw new IllegalArgumentException("This availability is no longer available");
        }
        if(!appointmentService.areResourcesAvailable(currentService.getRequiredResources(), availability.getDate(), start, currentService.getDurationMinutes())) { //check if resources available
            throw new IllegalArgumentException("This resource is already booked.");
        }
        Appointment appointment = availability.createAppointment(currentPatient, currentService, currentReferral, clinic, start, currentService.getDurationMinutes());

        if(appointment == null){
            return null; // that time no longer fits
        }

        Availability booked;
        try {
            booked = appointmentService.bookAndSave(availability, appointment);
        } catch (SQLException | RuntimeException e) {
            availability.getAppointments().remove(appointment); // nothing was saved, so undo
            ConsolePrinter.error("Could not book the appointment: " + e.getMessage());
            return null;
        }
        booked.getAppointments().add(appointment);

        this.currentPatient.addAppointment(appointment);
        this.clinic.addAppointment(appointment);
        this.activityLog.record(currentPatient, appointment);

        this.currentPatient = null;
        this.currentService = null;
        this.currentReferral = null;

        return appointment;
    }

    public List<Appointment> getAppointmentsForProfessional(Professional professional) {
        return clinic.getAppointments().stream()
                .filter(a -> a.getProfessional().getId() == professional.getId())
                .toList();
    }

    public void updateAppointmentStatus(Appointment appointment, AppointmentStatus status) throws SQLException {
        if (status == AppointmentStatus.CANCELLED) {
            appointmentService.cancelAppointment(appointment);
        } else {
            appointmentService.updateAppointment(appointment, status, appointment.getAdditionalNotes());
        }
    }

    public void updateAppointmentNotes(Professional professional, Appointment appointment, String additionalNotes) throws SQLException {
        if (appointment.getProfessional().getId() != professional.getId()) {
            throw new IllegalArgumentException("You cannot modify another professional's appointment.");
        }
        appointmentService.updateAppointment(appointment, appointment.getStatus(), additionalNotes);
    }

    public void completeAppointment(Professional professional, Appointment appointment, String additionalNotes) throws SQLException {
        if (appointment.getProfessional().getId() != professional.getId()) {
            throw new IllegalArgumentException("You cannot complete another professional's appointment.");
        }
        appointmentService.updateAppointment(appointment, AppointmentStatus.COMPLETED,additionalNotes);
    }

    public List<CalendarAppointmentRow> findAppointmentsOfProfessionalForCalendarFrom(int professionalId, LocalDate from) throws SQLException {
        return appointmentService.findAppointmentsOfProfessionalForCalendarFrom(professionalId, from);
    }
    public List<CalendarAppointmentRow> findAppointmentsOfPatientForCalendarFrom(int patientId, LocalDate from) throws SQLException{
        return appointmentService.findAppointmentsOfPatientForCalendarFrom(patientId, from);
    }
    public List<CalendarAppointmentRow> findAppointmentsOfReferralTypeForCalendarFrom(ReferralType referralType, LocalDate from) throws SQLException {
        return appointmentService.findAppointmentsOfReferralTypeForCalendarFrom(referralType, from);
    }
    public List<Availability> getReschedulingAvailabilities(Appointment appointment) {
        if (!clinic.getAppointments().contains(appointment)) {
            throw new IllegalArgumentException("The appointment does not belong to this clinic.");
        }
        return appointmentService.getReschedulingAvailabilities(appointment);
    }
    public void rescheduleAppointment(Appointment appointment, LocalDate newDate, LocalTime newStart) throws SQLException {
        if (!clinic.getAppointments().contains(appointment)) {
            throw new IllegalArgumentException("The appointment does not belong to this clinic.");
        }
        appointmentService.rescheduleAppointment(appointment, newDate, newStart);
        activityLog.record(appointment.getPatient(), appointment);
    }
}
