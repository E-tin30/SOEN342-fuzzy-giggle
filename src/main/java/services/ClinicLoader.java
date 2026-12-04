package services;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;

import database.rows.AppointmentRow;
import domain.Appointment;
import domain.AppointmentStatus;
import domain.Availability;
import domain.Clinic;
import domain.Patient;
import domain.Professional;
import domain.Resource;
import domain.Service;
import domain.Referral;

/**
 * Copies the professionals, services and availabilities stored in the database into the Clinic (the in-memory model).
 * Safe to call as many times as you like: slots that are already in the clinic are skipped,
 * so slots that were booked stay booked.
 */
public class ClinicLoader {
    private final Clinic clinic;
    private final AvailabilityService availabilityService;
    private final ProfessionalService professionalService;
    private final ServiceCatalogService serviceCatalogService;
    private final ResourceService resourceService;
    private final AppointmentService appointmentService;
    private final ReferralService referralService;

    // slots already copied into the clinic (professional id | date | start | end)
    private final Set<String> loaded = new HashSet<>();

    public ClinicLoader(Clinic clinic, AvailabilityService availabilityService, ProfessionalService professionalService, ServiceCatalogService serviceCatalogService, ResourceService resourceService, AppointmentService appointmentService, ReferralService referralService) {
        this.clinic = clinic;
        this.availabilityService = availabilityService;
        this.professionalService = professionalService;
        this.serviceCatalogService = serviceCatalogService;
        this.resourceService = resourceService;
        this.appointmentService = appointmentService;
        this.referralService = referralService;
    }

    private Professional findProfessional(int id) {
        for (Professional p : clinic.getProfessionals()) {
            if (p.getId() == id) return p;
        }
        return null;
    }

    private Patient findPatient(int id) {
        for (Patient p : clinic.getPatients()) {
            if (p.getId() == id) return p;
        }
        return null;
    }

    private Service findService(String name) {
        for (Service s : clinic.getOfferedServices()) {
            if (s.getName().equals(name)) return s;
        }
        return null;
    }

    // every service of the catalog is offered by the clinic
    private void loadServices() throws SQLException {
        for (Service service : serviceCatalogService.getAllServices()) {
            if (!clinic.offersService(service)) {
                clinic.addService(service);
            }
        }
    }

    // loads all resources and adds them to the clinic if not already there
    private void loadResources() throws SQLException {
        for (Resource fromDb : resourceService.getAllResources()) {
            boolean alreadyPresent = clinic.getResources().stream().anyMatch(r -> r.getId() == fromDb.getId());
            if (!alreadyPresent) {
                clinic.addResource(fromDb);
            }
        }
    }

    // puts the professional in the clinic with the services saved for them
    private void addToClinic(Professional professional) throws SQLException {
        for (Service service : serviceCatalogService.ensureDefaultServices(professional)) {
            if (!clinic.offersService(service)) {
                clinic.addService(service);
            }
            if (!professional.offersService(service)) {
                professional.addService(service);
            }
        }
        clinic.addProfessional(professional);
    }

    // puts the saved appointments back in the clinic, in their patient and in their booked slot
    private void loadAppointments() throws SQLException {
        for (AppointmentRow row : appointmentService.getAllAppointments()) {
            boolean alreadyPresent = clinic.getAppointments().stream().anyMatch(a -> a.getId() == row.id());
            if (alreadyPresent) continue;

            Professional professional = findProfessional(row.professionalId());
            Patient patient = findPatient(row.patientId());
            Service service = findService(row.serviceName());
            if (professional == null || patient == null || service == null) continue; // can't rebuild it without them

            LocalDate date = LocalDate.parse(row.date());
            LocalTime start = LocalTime.parse(row.startTime());
            LocalTime end = LocalTime.parse(row.endTime());

            Referral referral = null;

            if (row.referralId() != null) {
                referral = patient.getReferrals().stream()
                        .filter(r -> r.getId() == row.referralId())
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException(
                                "Referral not found for appointment "
                                        + row.id())
                        );
            }
            
            Appointment appointment = new Appointment(professional, patient, referral, clinic, service, date, start, end);
            appointment.setId(row.id());
            appointment.setStatus(AppointmentStatus.valueOf(row.status()));
            appointment.setAdditionalNotes(row.additionalNotes());

            if (appointment.getStatus() != AppointmentStatus.CANCELLED) {
                for (Availability slot : professional.getAvailabilities()) {
                    if (slot.isBooked() && slot.getDate().equals(date) && slot.getStart().equals(start) && slot.getEnd().equals(end)) {
                        slot.getAppointments().add(appointment);
                    }
                }
            }
            patient.addAppointment(appointment);
            clinic.addAppointment(appointment);
        }
    }

    public void sync() throws SQLException {
        loadServices();
        loadResources();

        for (Professional fromDb : professionalService.getAllProfessionals()) {
            if (findProfessional(fromDb.getId()) == null) {
                addToClinic(fromDb);
            }
        }

        for (Availability fromDb : availabilityService.getAllAvailabilities()) {
            Professional dbProfessional = fromDb.getProfessional();

            Professional professional = findProfessional(dbProfessional.getId());
            if (professional == null) {
                professional = dbProfessional;
                addToClinic(professional);
            }

            String key = professional.getId() + "|" + fromDb.getDate() + "|"
                    + fromDb.getStart() + "|" + fromDb.getEnd();
            if (loaded.add(key)) {
                boolean alreadyPresent = professional.getAvailabilities().stream().anyMatch(existing ->
                        existing.getDate().equals(fromDb.getDate())
                                && existing.getStart().equals(fromDb.getStart())
                                && existing.getEnd().equals(fromDb.getEnd()));
                if (!alreadyPresent) {
                    professional.addAvailability(new Availability(professional, fromDb.getDate(),
                            fromDb.getStart(), fromDb.getEnd(), fromDb.isBooked()));
                }
            }
        }
        referralService.loadReferrals(clinic);
        loadAppointments();
    }
}