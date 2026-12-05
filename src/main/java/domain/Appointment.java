package domain;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;

import lombok.Getter;
import lombok.Setter;

@Getter
public class Appointment {
    @Setter private int id; // set by db
    private final Professional professional;
    private final Patient patient;
    private final Referral referral;
    private final Clinic clinic;
    private final Service service;
    private LocalDate date;
    private LocalTime start;
    private LocalTime end;
    @Setter
    private AppointmentStatus status = AppointmentStatus.PENDING;
    @Setter
    private String additionalNotes = "";

    public Appointment(Professional professional, Patient patient, Referral referral, Clinic clinic, Service service, LocalDate date, LocalTime start, LocalTime end) {
        this.professional = professional;
        this.patient = patient;
        this.referral = referral;
        this.clinic = clinic;
        this.service = service;
        this.date = date;
        this.start = start;
        this.end = end;
    }

    public int getDurationMinutes() {
        return Math.toIntExact(Duration.between(start, end).toMinutes());
    }

    public void confirmAppointment() {
        setStatus(AppointmentStatus.CONFIRMED);
    }

    public void checkInAppointment() {
        setStatus(AppointmentStatus.CHECKED_IN);
    }

    public void completeAppointment() {
        setStatus(AppointmentStatus.COMPLETED);
    }

    public void cancelAppointment() {
        setStatus(AppointmentStatus.CANCELLED);
    }

    public boolean canReschedule() {
        return status == AppointmentStatus.PENDING || status == AppointmentStatus.CONFIRMED;
    }

    public void reschedule(LocalDate newDate, LocalTime newStart) {
        if (!canReschedule()) {
            throw new IllegalStateException("This appointment cannot be rescheduled.");
        }
        if (newDate == null || newStart == null) {
            throw new IllegalArgumentException("The new date and start time are required.");
        }
        int duration = getDurationMinutes();
        LocalTime newEnd = newStart.plusMinutes(duration);
        if (duration <= 0 || !newEnd.isAfter(newStart)) {
            throw new IllegalArgumentException("The appointment must end after its start time.");
        }
        this.date = newDate;
        this.start = newStart;
        this.end = newEnd;
    }
}
