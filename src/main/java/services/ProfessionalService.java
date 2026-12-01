package services;

import database.DatabaseGateway;
import database.rows.ProfessionalRow;
import domain.Professional;
import lombok.RequiredArgsConstructor;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@RequiredArgsConstructor
public class ProfessionalService {
    private final DatabaseGateway db;

    // returns false if this professional already exists
    public Professional registerProfessional(String first, String last, String title, String specialization,
                                        List<String> serviceNames) throws SQLException {
        if (first == null || last == null || title == null || specialization == null
                || first.isBlank() || last.isBlank() || title.isBlank() || specialization.isBlank()) {
            throw new IllegalArgumentException("All fields are required.");
        }
        db.begin();
        try {
            Professional professional = db.addProfessional(first, last, title, specialization);
            if (professional == null) {
                db.rollback();
                return null;
            }
            for (String name : serviceNames) {
                db.linkProfessionalToService(professional.getId(), name);
            }
            db.commit();
            return professional;
        } catch (Exception e) {
            db.rollback();
            throw e;
        }
    }

    public List<Professional> getAllProfessionals() throws SQLException {
        List<Professional> professionals = new ArrayList<>();
        for (ProfessionalRow r : db.findAllProfessionals()) {
            professionals.add(new Professional(r.id(), r.firstName(), r.lastName(), r.title(), r.specialization()));
        }
        return professionals;
    }
}