package database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import database.rows.AppointmentRow;
import database.rows.AvailabilityRow;
import database.rows.CalendarAppointmentRow;
import database.rows.PatientRow;
import database.rows.ProfessionalRow;
import database.rows.ReferralRow;
import database.rows.ResourceRow;
import database.rows.ServiceRow;
import database.rows.WaitlistRow;
import domain.Availability;
import domain.Professional;
import domain.ReferralType;
import domain.Resource;

//This class is the only one to have SQL statements. It controls the access to the database
public class DatabaseGateway implements AutoCloseable {

    private final Connection conn;
    private final PreparedStatement findProfessional;
    private final PreparedStatement insertProfessional;
    private final PreparedStatement insertAvailability;
    private final PreparedStatement removeAvailability;
    private final PreparedStatement releaseAvailability;
    private final PreparedStatement selectAllAvailabilities;
    private final PreparedStatement insertPatient;
    private final PreparedStatement selectAllPatients;
    private final PreparedStatement selectAllProfessionals;
    private final PreparedStatement insertService;
    private final PreparedStatement selectAllServices;
    private final PreparedStatement linkProfessionalToService;
    private final PreparedStatement linkProfessionalToSpecialization;
    private final PreparedStatement selectServicesOfProfessional;
    private final PreparedStatement insertResource;
    private final PreparedStatement selectAllResources;
    private final PreparedStatement insertReferral;
    private final PreparedStatement selectAllReferrals;
    private final PreparedStatement linkServiceToResource;
    private final PreparedStatement selectResourcesOfService;
    private final PreparedStatement insertWaitlistEntry;
    private final PreparedStatement selectActiveWaitlist;
    private final PreparedStatement updateWaitlistPriority;
    private final PreparedStatement updateWaitlistStatus;
    private final PreparedStatement insertAppointment;
    private final PreparedStatement selectAllAppointments;
    private final PreparedStatement updateAppointment;
    private final PreparedStatement selectCalendarAppointmentsByProfessional;
    private final PreparedStatement selectCalendarAppointmentsByPatient;
    private final PreparedStatement selectCalendarAppointmentsByReferralType;

    private final Map<List<String>, Professional> professionalCache = new HashMap<>();

    public DatabaseGateway(String url) throws SQLException {
        conn = DriverManager.getConnection(url);
        try {
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS professional (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            first_name TEXT NOT NULL,
                            last_name TEXT NOT NULL,
                            title TEXT NOT NULL,
                            specialization TEXT NOT NULL,
                            UNIQUE(first_name, last_name, title, specialization)
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS availability (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            date TEXT NOT NULL,
                            start_time TEXT NOT NULL,
                            end_time TEXT NOT NULL,
                            is_booked INTEGER NOT NULL DEFAULT 0,
                            professional_id INTEGER NOT NULL REFERENCES professional(id),
                            UNIQUE(professional_id, date, start_time)
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS patient (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            first_name TEXT NOT NULL,
                            last_name TEXT NOT NULL,
                            date_of_birth TEXT NOT NULL,
                            phone_number TEXT NOT NULL,
                            ramq TEXT UNIQUE,
                            insurance TEXT
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS service (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL UNIQUE,
                            specialization TEXT NOT NULL,
                            requires_referral INTEGER NOT NULL DEFAULT 0,
                            duration_minutes INTEGER NOT NULL CHECK (duration_minutes > 0)
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS professional_service (
                            professional_id INTEGER NOT NULL REFERENCES professional(id),
                            service_id INTEGER NOT NULL REFERENCES service(id),
                            PRIMARY KEY (professional_id, service_id)
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS resource (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL UNIQUE,
                            type TEXT NOT NULL CHECK (type IN ('ROOM', 'EQUIPMENT', 'ROLE'))
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS service_resource (
                            service_id INTEGER NOT NULL REFERENCES service(id),
                            resource_id INTEGER NOT NULL REFERENCES resource(id),
                            PRIMARY KEY (service_id, resource_id)
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS waitlist_entry (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            patient_id INTEGER NOT NULL REFERENCES patient(id),
                            professional_id INTEGER REFERENCES professional(id),
                            specialization TEXT,
                            date_from TEXT,
                            date_to TEXT,
                            priority INTEGER NOT NULL DEFAULT 3 CHECK (priority BETWEEN 1 AND 5),
                            status TEXT NOT NULL DEFAULT 'WAITING'
                                CHECK (status IN ('WAITING', 'OFFERED', 'REMOVED', 'BOOKED')),
                            created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            CHECK (professional_id IS NOT NULL OR specialization IS NOT NULL)
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS appointment (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            professional_id INTEGER NOT NULL REFERENCES professional(id),
                            patient_id INTEGER NOT NULL REFERENCES patient(id),
                            service_id INTEGER NOT NULL REFERENCES service(id),
                            referral_id INTEGER REFERENCES referral(id),
                            clinic_id INTEGER,
                            date TEXT NOT NULL,
                            start_time TEXT NOT NULL,
                            end_time TEXT NOT NULL,
                            status TEXT NOT NULL DEFAULT 'PENDING'
                                CHECK (status IN ('PENDING', 'CONFIRMED','CHECKED_IN', 'COMPLETED', 'CANCELLED')),
                            additional_notes TEXT NOT NULL DEFAULT ''
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS clinic (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL,
                            location TEXT NOT NULL
                        )""");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS referral (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            patient_id INTEGER NOT NULL REFERENCES patient(id),
                            referring_physician TEXT NOT NULL,
                            referral_type TEXT NOT NULL
                                CHECK (referral_type IN ('SPECIALITY', 'PHYSICIAN')),
                            requested_specialty TEXT,
                            requested_professional_id INTEGER REFERENCES professional(id),
                            clinical_reason TEXT NOT NULL,
                            priority TEXT NOT NULL,
                            status TEXT NOT NULL DEFAULT 'ACTIVE'
                                CHECK (status IN ('ACTIVE', 'COMPLETED', 'CANCELLED')),
                            CHECK (
                                (referral_type = 'SPECIALITY'
                                    AND requested_specialty IS NOT NULL)
                                OR
                                (referral_type = 'PHYSICIAN'
                                    AND requested_professional_id IS NOT NULL)
                            )
                        )""");
            }

            findProfessional = conn.prepareStatement(
                    "SELECT id, first_name, last_name, title, specialization "
                            + "FROM professional "
                            + "WHERE first_name=? AND last_name=? AND title=? AND specialization=?"
            );
            insertProfessional = conn.prepareStatement(
                    "INSERT INTO professional(first_name, last_name, title, specialization) VALUES(?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS);
            insertAvailability = conn.prepareStatement(
                "INSERT OR IGNORE INTO availability(date, start_time, end_time, professional_id, is_booked) "
                        + "VALUES(?,?,?,?,?)");
            removeAvailability = conn.prepareStatement(
                    "DELETE FROM availability WHERE professional_id = ? AND date = ? AND start_time = ?");
            selectAllAvailabilities = conn.prepareStatement("""
                    SELECT p.id, p.first_name, p.last_name, p.title, p.specialization,
                           a.date, a.start_time, a.end_time, a.is_booked
                    FROM availability a
                    JOIN professional p ON p.id = a.professional_id
                    ORDER BY p.last_name, p.first_name, a.date, a.start_time
                    """);
            releaseAvailability = conn.prepareStatement("""
                UPDATE availability
                SET is_booked = 0
                WHERE professional_id = ?
                AND date = ?
                AND start_time = ?
                AND end_time = ?
                AND is_booked = 1
                """);
            insertPatient = conn.prepareStatement("INSERT OR IGNORE INTO patient(first_name, last_name, date_of_birth, phone_number, ramq, insurance) VALUES(?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS);
            selectAllPatients = conn.prepareStatement(
                    "SELECT id, first_name, last_name, date_of_birth, phone_number, ramq, insurance "+ "FROM patient ORDER BY last_name, first_name");
            selectAllProfessionals = conn.prepareStatement(
                    "SELECT id, first_name, last_name, title, specialization FROM professional ORDER BY last_name, first_name");
            insertService = conn.prepareStatement(
                    "INSERT OR IGNORE INTO service(name, specialization, requires_referral, duration_minutes) VALUES(?,?,?,?)");
            selectAllServices = conn.prepareStatement(
                    "SELECT name, specialization, requires_referral, duration_minutes FROM service ORDER BY id");
            linkProfessionalToService = conn.prepareStatement(
                    "INSERT OR IGNORE INTO professional_service(professional_id, service_id) "
                            + "SELECT ?, id FROM service WHERE name = ?");
            linkProfessionalToSpecialization = conn.prepareStatement(
                    "INSERT OR IGNORE INTO professional_service(professional_id, service_id) "
                            + "SELECT ?, id FROM service WHERE specialization = ?");
            selectServicesOfProfessional = conn.prepareStatement("""
                    SELECT s.name, s.specialization, s.requires_referral, s.duration_minutes
                    FROM professional_service ps
                    JOIN service s ON s.id = ps.service_id
                    WHERE ps.professional_id = ?
                    ORDER BY s.id
                    """);
            insertResource = conn.prepareStatement("INSERT OR IGNORE INTO resource(name, type) VALUES(?,?)");
            selectAllResources = conn.prepareStatement("SELECT id, name, type FROM resource ORDER BY id");
            insertReferral = conn.prepareStatement("""
                    INSERT INTO referral(
                        patient_id,
                        referring_physician,
                        referral_type,
                        requested_specialty,
                        requested_professional_id,
                        clinical_reason,
                        priority,
                        status
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            selectAllReferrals = conn.prepareStatement("""
                    SELECT id, patient_id, referring_physician,
                        referral_type, requested_specialty,
                        requested_professional_id, clinical_reason,
                        priority, status
                    FROM referral
                    ORDER BY id
                    """);
            linkServiceToResource = conn.prepareStatement(
                    "INSERT OR IGNORE INTO service_resource(service_id, resource_id) "
                            + "SELECT s.id, r.id FROM service s, resource r WHERE s.name = ? AND r.name = ?");
            selectResourcesOfService = conn.prepareStatement("""
                    SELECT r.id, r.name, r.type
                    FROM service_resource sr
                    JOIN service s ON s.id = sr.service_id
                    JOIN resource r ON r.id = sr.resource_id
                    WHERE s.name = ?
                    ORDER BY r.id
                    """);
            insertWaitlistEntry = conn.prepareStatement(
                    "INSERT INTO waitlist_entry(patient_id, professional_id, specialization, date_from, date_to, priority) "
                            + "VALUES(?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS);
            selectActiveWaitlist = conn.prepareStatement("""
                    SELECT id, patient_id, professional_id, specialization, date_from, date_to, priority, status
                    FROM waitlist_entry
                    WHERE status IN ('WAITING', 'OFFERED')
                    ORDER BY priority, created_at, id
                    """);
            updateWaitlistPriority = conn.prepareStatement("UPDATE waitlist_entry SET priority = ? WHERE id = ?");
            updateWaitlistStatus = conn.prepareStatement("UPDATE waitlist_entry SET status = ? WHERE id = ?");
            insertAppointment = conn.prepareStatement(
                "INSERT OR IGNORE INTO appointment(professional_id, patient_id, service_id, referral_id, "
                        + "clinic_id, date, start_time, end_time, status, additional_notes) "
                        + "SELECT ?, ?, id, ?, ?, ?, ?, ?, ?, ? FROM service WHERE name = ?",
                Statement.RETURN_GENERATED_KEYS);
            selectAllAppointments = conn.prepareStatement("""
                    SELECT a.id, a.professional_id, a.patient_id, s.name AS service_name,
                        a.referral_id, a.clinic_id, a.date, a.start_time, a.end_time,
                        a.status, a.additional_notes
                    FROM appointment a
                    JOIN service s ON s.id = a.service_id
                    ORDER BY a.date, a.start_time
                    """);
            updateAppointment = conn.prepareStatement(
                "UPDATE appointment SET status = ?, additional_notes = ? WHERE id = ?");
            selectCalendarAppointmentsByProfessional = conn.prepareStatement("""
                    SELECT id, date, start_time, end_time
                    FROM appointment
                    WHERE professional_id = ?
                      AND date >= ?
                      AND status <> 'CANCELLED'
                    ORDER BY date, start_time
                    """);
            selectCalendarAppointmentsByPatient = conn.prepareStatement("""
                    SELECT a.id, a.date, a.start_time, a.end_time, p.title, p.first_name, p.last_name
                    FROM appointment a
                    JOIN professional p ON p.id = a.professional_id
                    WHERE a.patient_id = ?
                      AND a.date >= ?
                      AND a.status <> 'CANCELLED'
                    ORDER BY a.date, a.start_time
                    """);
            selectCalendarAppointmentsByReferralType = conn.prepareStatement("""
                SELECT a.id, a.date, a.start_time, a.end_time
                FROM appointment a
                JOIN referral r ON r.id = a.referral_id
                WHERE r.referral_type = ?
                  AND a.date >= ?
                  AND a.status <> 'CANCELLED'
                ORDER BY a.date, a.start_time
                """);
        } catch (SQLException e) {
            conn.close();
            throw e;
        }
    }

    public void begin() throws SQLException {
        conn.setAutoCommit(false);
    }

    public void commit() throws SQLException {
        conn.commit();
        conn.setAutoCommit(true);
    }

    public void rollback() throws SQLException {
        conn.rollback();
        conn.setAutoCommit(true);
        professionalCache.clear();
    }

    public Professional findOrCreateProfessional(
            String firstName,
            String lastName,
            String title,
            String specialization
    ) throws SQLException {

        List<String> key = List.of(firstName, lastName, title, specialization);

        Professional cached = professionalCache.get(key);
        if (cached != null) {
            return cached;
        }

        findProfessional.setString(1, firstName);
        findProfessional.setString(2, lastName);
        findProfessional.setString(3, title);
        findProfessional.setString(4, specialization);

        try (ResultSet rs = findProfessional.executeQuery()) {
            if (rs.next()) {
                Professional professional = new Professional(
                        rs.getInt("id"),
                        rs.getString("first_name"),
                        rs.getString("last_name"),
                        rs.getString("title"),
                        rs.getString("specialization")
                );

                professionalCache.put(key, professional);
                return professional;
            }
        }

        insertProfessional.setString(1, firstName);
        insertProfessional.setString(2, lastName);
        insertProfessional.setString(3, title);
        insertProfessional.setString(4, specialization);

        insertProfessional.executeUpdate();

        try (ResultSet keys = insertProfessional.getGeneratedKeys()) {
            if (!keys.next()) {
                throw new SQLException("Failed to retrieve generated professional ID.");
            }

            Professional professional = new Professional(
                    keys.getInt(1),
                    firstName,
                    lastName,
                    title,
                    specialization
            );

            professionalCache.put(key, professional);
            return professional;
        }
    }

    // adds an availability into the database
    public boolean addAvailability(int professional_id, LocalDate date,
                                   LocalTime start, LocalTime end, boolean isBooked) throws SQLException {
        insertAvailability.setString(1, date.toString());   // yyyy-MM-dd
        insertAvailability.setString(2, start.toString());  // HH:mm
        insertAvailability.setString(3, end.toString());
        insertAvailability.setInt(4, professional_id);
        insertAvailability.setBoolean(5, isBooked);
        return insertAvailability.executeUpdate() > 0;
    }

    //removes availability from database
    public boolean removeAvailability(Availability availability) throws SQLException {
        removeAvailability.setInt(1, availability.getProfessional().getId());
        removeAvailability.setString(2, availability.getDate().toString());
        removeAvailability.setString(3, availability.getStart().toString());
        return removeAvailability.executeUpdate() > 0;
    }

    public boolean releaseAvailability(Availability availability) throws SQLException {
        releaseAvailability.setInt(1, availability.getProfessional().getId());
        releaseAvailability.setString(2, availability.getDate().toString());
        releaseAvailability.setString(3, availability.getStart().toString());
        releaseAvailability.setString(4, availability.getEnd().toString());
        return releaseAvailability.executeUpdate() > 0;
    }

    // finds and returns all the availabilities from the database
    public List<AvailabilityRow> findAllAvailabilities() throws SQLException {
        List<AvailabilityRow> rows = new ArrayList<>();
        try (ResultSet rs = selectAllAvailabilities.executeQuery()) {
            while (rs.next()) {
                rows.add(new AvailabilityRow(
                        rs.getInt("id"),
                        rs.getString("first_name"),
                        rs.getString("last_name"),
                        rs.getString("title"),
                        rs.getString("specialization"),
                        rs.getString("date"),
                        rs.getString("start_time"),
                        rs.getString("end_time"),
                        rs.getBoolean("is_booked")));
            }
        }
        return rows;
    }

    // adds a patient, returns false if the RAMQ number already exists
    public int addPatient(String first, String last, LocalDate dob, String phone, String ramq, String insurance) throws SQLException {
        insertPatient.setString(1, first);
        insertPatient.setString(2, last);
        insertPatient.setString(3, dob.toString());
        insertPatient.setString(4, phone);
        if (ramq == null) {
            insertPatient.setNull(5, Types.VARCHAR);
        } else {
            insertPatient.setString(5, ramq);
        }

        if (insurance == null) {
            insertPatient.setNull(6, Types.VARCHAR);
        } else {
            insertPatient.setString(6, insurance);
        }
        if (insertPatient.executeUpdate() == 0) return -1;
        try (ResultSet keys = insertPatient.getGeneratedKeys()) {
            keys.next();
            return keys.getInt(1);
        }
    }

    public List<PatientRow> findAllPatients() throws SQLException {
        List<PatientRow> rows = new ArrayList<>();
        try (ResultSet rs = selectAllPatients.executeQuery()) {
            while (rs.next()) {
                rows.add(new PatientRow(
                        rs.getInt("id"),
                        rs.getString("first_name"),
                        rs.getString("last_name"),
                        rs.getString("date_of_birth"),
                        rs.getString("phone_number"),
                        rs.getString("ramq"),
                        rs.getString("insurance")));
            }
        }
        return rows;
    }

    // creates a professional, returns the professional or returns the one that already exists
    public Professional addProfessional(
            String firstName,
            String lastName,
            String title,
            String specialization
    ) throws SQLException {

        return findOrCreateProfessional(
                firstName,
                lastName,
                title,
                specialization
        );
    }

    public List<ProfessionalRow> findAllProfessionals() throws SQLException {
        List<ProfessionalRow> rows = new ArrayList<>();
        try (ResultSet rs = selectAllProfessionals.executeQuery()) {
            while (rs.next()) {
                rows.add(new ProfessionalRow(rs.getInt("id"), rs.getString("first_name"),
                        rs.getString("last_name"), rs.getString("title"), rs.getString("specialization")));
            }
        }
        return rows;
    }

    public boolean addService(String name, String specialization, boolean requiresReferral, int minutes) throws SQLException {
        insertService.setString(1, name);
        insertService.setString(2, specialization);
        insertService.setBoolean(3, requiresReferral);
        insertService.setInt(4, minutes);
        return insertService.executeUpdate() > 0;
    }

    public List<ServiceRow> findAllServices() throws SQLException {
        List<ServiceRow> rows = new ArrayList<>();
        try (ResultSet rs = selectAllServices.executeQuery()) {
            while (rs.next()) {
                rows.add(new ServiceRow(rs.getString("name"), rs.getString("specialization"),
                        rs.getBoolean("requires_referral"), rs.getInt("duration_minutes")));
            }
        }
        return rows;
    }

    public boolean linkProfessionalToService(int professionalId, String serviceName) throws SQLException {
        linkProfessionalToService.setInt(1, professionalId);
        linkProfessionalToService.setString(2, serviceName);
        return linkProfessionalToService.executeUpdate() > 0;
    }

    // links the professional to every service tagged with that specialization
    public boolean linkProfessionalToSpecialization(int professionalId, String specialization) throws SQLException {
        linkProfessionalToSpecialization.setInt(1, professionalId);
        linkProfessionalToSpecialization.setString(2, specialization);
        return linkProfessionalToSpecialization.executeUpdate() > 0;
    }

    public List<ServiceRow> findServicesOfProfessional(int professionalId) throws SQLException {
        List<ServiceRow> rows = new ArrayList<>();
        selectServicesOfProfessional.setInt(1, professionalId);
        try (ResultSet rs = selectServicesOfProfessional.executeQuery()) {
            while (rs.next()) {
                rows.add(new ServiceRow(rs.getString("name"), rs.getString("specialization"),
                        rs.getBoolean("requires_referral"), rs.getInt("duration_minutes")));
            }
        }
        return rows;
    }

    // returns false if a resource with this name already exists
    public boolean addResource(String name, String type) throws SQLException {
        insertResource.setString(1, name);
        insertResource.setString(2, type);
        return insertResource.executeUpdate() > 0;
    }

    public List<ResourceRow> findAllResources() throws SQLException {
        List<ResourceRow> rows = new ArrayList<>();
        try (ResultSet rs = selectAllResources.executeQuery()) {
            while (rs.next()) {
                rows.add(new ResourceRow(rs.getInt("id"), rs.getString("name"), rs.getString("type")));
            }
        }
        return rows;
    }

    public int addReferral(int patientId, String referringPhysician, String referralType, String requestedSpecialty, Integer requestedProfessionalId, String clinicalReason, String priority, String status) throws SQLException {
        insertReferral.setInt(1, patientId);
        insertReferral.setString(2, referringPhysician);
        insertReferral.setString(3, referralType);
        insertReferral.setString(4, requestedSpecialty);
        if (requestedProfessionalId == null) {
            insertReferral.setNull(5, Types.INTEGER);
        } else {
            insertReferral.setInt(5, requestedProfessionalId);
        }
        insertReferral.setString(6, clinicalReason);
        insertReferral.setString(7, priority);
        insertReferral.setString(8, status);
        if (insertReferral.executeUpdate() == 0) {
            return -1;
        }
        try (ResultSet keys = insertReferral.getGeneratedKeys()) {
            keys.next();
            return keys.getInt(1);
        }
    }

    public List<ReferralRow> findAllReferrals() throws SQLException {
        List<ReferralRow> rows = new ArrayList<>();
        try (ResultSet rs = selectAllReferrals.executeQuery()) {
            while (rs.next()) {
                int professionalId = rs.getInt("requested_professional_id");
                Integer requestedProfessionalId = rs.wasNull() ? null : professionalId;
                rows.add(
                    new ReferralRow(rs.getInt("id"), rs.getInt("patient_id"), rs.getString("referring_physician"), rs.getString("referral_type"), rs.getString("requested_specialty"), requestedProfessionalId, rs.getString("clinical_reason"), rs.getString("priority"), rs.getString("status"))
                );
            }
        }
        return rows;
    }

    public boolean linkServiceToResource(String serviceName, String resourceName) throws SQLException {
        linkServiceToResource.setString(1, serviceName);
        linkServiceToResource.setString(2, resourceName);
        return linkServiceToResource.executeUpdate() > 0;
    }

    public List<ResourceRow> findResourcesOfService(String serviceName) throws SQLException {
        List<ResourceRow> rows = new ArrayList<>();
        selectResourcesOfService.setString(1, serviceName);
        try (ResultSet rs = selectResourcesOfService.executeQuery()) {
            while (rs.next()) {
                rows.add(new ResourceRow(rs.getInt("id"), rs.getString("name"), rs.getString("type")));
            }
        }
        return rows;
    }

    // returns the new entry id
    public int addWaitlistEntry(int patientId, Integer professionalId, String specialization,
                                LocalDate from, LocalDate to, int priority) throws SQLException {
        insertWaitlistEntry.setInt(1, patientId);
        if (professionalId == null) {
            insertWaitlistEntry.setNull(2, Types.INTEGER);
        } else {
            insertWaitlistEntry.setInt(2, professionalId);
        }
        insertWaitlistEntry.setString(3, specialization);
        insertWaitlistEntry.setString(4, from == null ? null : from.toString());
        insertWaitlistEntry.setString(5, to == null ? null : to.toString());
        insertWaitlistEntry.setInt(6, priority);
        insertWaitlistEntry.executeUpdate();
        try (ResultSet keys = insertWaitlistEntry.getGeneratedKeys()) {
            keys.next();
            return keys.getInt(1);
        }
    }

    // entries still waiting or offered, highest priority first
    public List<WaitlistRow> findActiveWaitlist() throws SQLException {
        List<WaitlistRow> rows = new ArrayList<>();
        try (ResultSet rs = selectActiveWaitlist.executeQuery()) {
            while (rs.next()) {
                int professionalId = rs.getInt("professional_id");
                Integer professional = rs.wasNull() ? null : professionalId;
                rows.add(new WaitlistRow(rs.getInt("id"), rs.getInt("patient_id"), professional,
                        rs.getString("specialization"), rs.getString("date_from"), rs.getString("date_to"),
                        rs.getInt("priority"), rs.getString("status")));
            }
        }
        return rows;
    }

    public boolean setWaitlistPriority(int id, int priority) throws SQLException {
        updateWaitlistPriority.setInt(1, priority);
        updateWaitlistPriority.setInt(2, id);
        return updateWaitlistPriority.executeUpdate() > 0;
    }

    public boolean setWaitlistStatus(int id, String status) throws SQLException {
        updateWaitlistStatus.setString(1, status);
        updateWaitlistStatus.setInt(2, id);
        return updateWaitlistStatus.executeUpdate() > 0;
    }

    //Appointments
    public int addAppointment(int professionalId, int patientId, String serviceName,
                          Integer referralId, Integer clinicId,
                          LocalDate date, LocalTime start, LocalTime end,
                          String status, String additionalNotes) throws SQLException {
        insertAppointment.setInt(1, professionalId);
        insertAppointment.setInt(2, patientId);
        if (referralId == null) {
            insertAppointment.setNull(3, Types.INTEGER);
        } else {
            insertAppointment.setInt(3, referralId);
        }
        if (clinicId == null) {
            insertAppointment.setNull(4, Types.INTEGER);
        } else {
            insertAppointment.setInt(4, clinicId);
        }
        insertAppointment.setString(5, date.toString());
        insertAppointment.setString(6, start.toString());
        insertAppointment.setString(7, end.toString());
        insertAppointment.setString(8, status);
        insertAppointment.setString(9, additionalNotes);
        insertAppointment.setString(10, serviceName);
        if (insertAppointment.executeUpdate() == 0) return -1;
        try (ResultSet keys = insertAppointment.getGeneratedKeys()) {
            keys.next();
            return keys.getInt(1);
        }
    }

    public List<AppointmentRow> findAllAppointments() throws SQLException {
        List<AppointmentRow> rows = new ArrayList<>();
        try (ResultSet rs = selectAllAppointments.executeQuery()) {
            while (rs.next()) {
                rows.add(new AppointmentRow(
                        rs.getInt("id"),
                        rs.getInt("professional_id"),
                        rs.getInt("patient_id"),
                        rs.getString("service_name"),
                        (Integer) rs.getObject("referral_id"),
                        (Integer) rs.getObject("clinic_id"),
                        rs.getString("date"),
                        rs.getString("start_time"),
                        rs.getString("end_time"),
                        rs.getString("status"),
                        rs.getString("additional_notes")));
            }
        }
        return rows;
    }

    public boolean updateAppointment(int id, String status, String additionalNotes) throws SQLException {
        updateAppointment.setString(1, status);
        updateAppointment.setString(2, additionalNotes);
        updateAppointment.setInt(3, id);

        return updateAppointment.executeUpdate() > 0;
    }

    public boolean updateAppointmentSchedule(int id, LocalDate date, LocalTime start, LocalTime end) throws SQLException {
        String sql = """
                UPDATE appointment
                SET date = ?,
                    start_time = ?,
                    end_time = ?
                WHERE id = ?
                AND status IN ('PENDING', 'CONFIRMED')
                """;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, date.toString());
            stmt.setString(2, start.toString());
            stmt.setString(3, end.toString());
            stmt.setInt(4, id);
            return stmt.executeUpdate() == 1;
        }
    }

    public List<CalendarAppointmentRow> findAppointmentsOfProfessionalForCalendarFrom(int professionalId, LocalDate from) throws SQLException {
        List<CalendarAppointmentRow> result = new ArrayList<>();
        selectCalendarAppointmentsByProfessional.setInt(1, professionalId);
        selectCalendarAppointmentsByProfessional.setString(2, from.toString());
        try (ResultSet rs = selectCalendarAppointmentsByProfessional.executeQuery()) {
            while (rs.next()) {
                LocalDate date = LocalDate.parse(rs.getString("date"));
                LocalDateTime start = LocalDateTime.of(date, LocalTime.parse(rs.getString("start_time")));
                LocalDateTime end = LocalDateTime.of(date, LocalTime.parse(rs.getString("end_time")));
                result.add(new CalendarAppointmentRow(rs.getInt("id"), start, end, null, null));
            }
        }
        return result;
    }

    public List<CalendarAppointmentRow> findAppointmentsOfPatientForCalendarFrom(int patientId, LocalDate from) throws SQLException {
        List<CalendarAppointmentRow> result = new ArrayList<>();
        selectCalendarAppointmentsByPatient.setInt(1, patientId);
        selectCalendarAppointmentsByPatient.setString(2, from.toString());
        try (ResultSet rs = selectCalendarAppointmentsByPatient.executeQuery()) {
            while (rs.next()) {
                LocalDate date = LocalDate.parse(rs.getString("date"));
                LocalDateTime start = LocalDateTime.of(date, LocalTime.parse(rs.getString("start_time")));
                LocalDateTime end = LocalDateTime.of(date, LocalTime.parse(rs.getString("end_time")));
                String professional = rs.getString("title") + " "
                        + rs.getString("first_name") + " "
                        + rs.getString("last_name");
                result.add(new CalendarAppointmentRow(rs.getInt("id"), start, end, professional, null));
            }
        }
        return result;
    }

    public List<CalendarAppointmentRow> findAppointmentsOfReferralTypeForCalendarFrom(ReferralType referralType, LocalDate from) throws SQLException {
        List<CalendarAppointmentRow> result = new ArrayList<>();
        selectCalendarAppointmentsByReferralType.setString(1, referralType.name());
        selectCalendarAppointmentsByReferralType.setString(2, from.toString());
        try (ResultSet rs = selectCalendarAppointmentsByReferralType.executeQuery()) {
            while (rs.next()) {
                LocalDate date = LocalDate.parse(rs.getString("date"));
                LocalDateTime start = LocalDateTime.of(date, LocalTime.parse(rs.getString("start_time")));
                LocalDateTime end = LocalDateTime.of(date, LocalTime.parse(rs.getString("end_time")));
                result.add(new CalendarAppointmentRow(rs.getInt("id"), start, end, null, referralType));
            }
        }
        return result;
    }
    public boolean areResourcesAvailable(List<Resource> resources, LocalDate date, LocalTime start, int durationInMinutes) throws SQLException {
        return areResourcesAvailable(resources, date, start, durationInMinutes,-1);
    }
    public boolean areResourcesAvailable(List<Resource> resources, LocalDate date, LocalTime start, int durationInMinutes, int excludedAppointmentId) throws SQLException {
        LocalTime end = start.plusMinutes(durationInMinutes);
        String sql = """
                SELECT COUNT(*)
                FROM appointment a
                JOIN service_resource sr
                    ON sr.service_id = a.service_id
                JOIN resource r
                    ON r.id = sr.resource_id
                WHERE r.id = ?
                AND a.date = ?
                AND a.status <> 'CANCELLED'
                AND time(a.start_time) < time(?)
                AND time(a.end_time) > time(?)
                AND a.id <> ?
                """;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            for (Resource resource : resources) {
                stmt.setInt(1, resource.getId());
                stmt.setString(2, date.toString());
                stmt.setString(3, end.toString());
                stmt.setString(4, start.toString());
                stmt.setInt(5, excludedAppointmentId);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next() && rs.getInt(1) > 0) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    // forced by the AutoCloseable interface to clear everything
    @Override
    public void close() throws SQLException {
        findProfessional.close();
        insertProfessional.close();
        insertAvailability.close();
        selectAllAvailabilities.close();
        removeAvailability.close();
        releaseAvailability.close();
        insertPatient.close();
        selectAllPatients.close();
        selectAllProfessionals.close();
        insertService.close();
        selectAllServices.close();
        linkProfessionalToService.close();
        linkProfessionalToSpecialization.close();
        selectServicesOfProfessional.close();
        insertResource.close();
        selectAllResources.close();
        insertReferral.close();
        selectAllReferrals.close();
        linkServiceToResource.close();
        selectResourcesOfService.close();
        insertWaitlistEntry.close();
        selectActiveWaitlist.close();
        updateWaitlistPriority.close();
        updateWaitlistStatus.close();
        insertAppointment.close();
        selectAllAppointments.close();
        updateAppointment.close();
        selectCalendarAppointmentsByProfessional.close();
        selectCalendarAppointmentsByPatient.close();
        selectCalendarAppointmentsByReferralType.close();
        conn.close();
    }

    public boolean hasProfessionalConflict(int professionalId, LocalDate date, LocalTime start, LocalTime end, int excludedAppointmentId) throws SQLException {
        String sql = """
                SELECT 1
                FROM appointment
                WHERE professional_id = ?
                AND date = ?
                AND status <> 'CANCELLED'
                AND time(start_time) < time(?)
                AND time(end_time) > time(?)
                AND id <> ?
                LIMIT 1
                """;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, professionalId);
            stmt.setString(2, date.toString());
            stmt.setString(3, end.toString());
            stmt.setString(4, start.toString());
            stmt.setInt(5, excludedAppointmentId);

            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean removeAvailabilityForReschedule(Availability availability) throws SQLException {
        String sql = """
                DELETE FROM availability
                WHERE professional_id = ?
                AND date = ?
                AND start_time = ?
                AND end_time = ?
                AND is_booked = ?
                """;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setInt(1, availability.getProfessional().getId());
            stmt.setString(2, availability.getDate().toString());
            stmt.setString(3, availability.getStart().toString());
            stmt.setString(4, availability.getEnd().toString());
            stmt.setBoolean(5, availability.isBooked());
            return stmt.executeUpdate() == 1;
        }
    }
    public boolean updateReferralStatus(int id, String status) throws SQLException {
        String sql = """
                UPDATE referral
                SET status = ?
                WHERE id = ?
                AND status = 'ACTIVE'
                """;
        try (PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, status);
            stmt.setInt(2, id);
            return stmt.executeUpdate() == 1;
        }
    }
}