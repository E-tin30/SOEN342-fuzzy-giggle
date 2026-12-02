package services;

import database.rows.AppointmentRow;
import database.rows.CalendarAppointmentRow;
import database.DatabaseGateway;
import domain.Appointment;
import domain.Availability;
import domain.ReferralType;
import lombok.RequiredArgsConstructor;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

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

    public List<AppointmentRow> getAllAppointments() throws SQLException {
        return db.findAllAppointments();
    }

    // helpers
    private void insert(Appointment a) throws SQLException {
        int id = db.addAppointment(a.getProfessional().getId(), a.getPatient().getId(), a.getService().getName(), a.getReferral().getId(), a.getClinic().getId(), a.getDate(), a.getStart(), a.getEnd(), a.getStatus().toString());
        if (id == -1) throw new SQLException("Could not save the appointment");
        a.setId(id);
    }

    public List<CalendarAppointmentRow> findAppointmentsOfProfessionalForCalendarFrom(int professionalId, LocalDate from) throws SQLException {
        db.begin();
        try{
            return db.findAppointmentsOfProfessionalForCalendarFrom(professionalId, from);
        } catch (SQLException e) {
            db.rollback();
            throw e;
        }
    }

    public List<CalendarAppointmentRow> findAppointmentsOfPatientForCalendarFrom(int patientId, LocalDate from) throws SQLException{
        db.begin();
        try{
            return db.findAppointmentsOfPatientForCalendarFrom(patientId, from);
        } catch (SQLException e) {
            db.rollback();
            throw e;
        }
    }

    public List<CalendarAppointmentRow> findAppointmentsOfReferralTypeForCalendarFrom(ReferralType referralType, LocalDate from) throws SQLException {
        db.begin();
        try{
            return db.findAppointmentsOfReferralTypeForCalendarFrom(referralType, from);
        } catch (SQLException e) {
            db.rollback();
            throw e;
        }
    }
}