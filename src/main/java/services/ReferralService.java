package services;

import database.DatabaseGateway;
import database.rows.ReferralRow;
import domain.*;
import lombok.RequiredArgsConstructor;

import java.sql.SQLException;

@RequiredArgsConstructor
public class ReferralService {
    private final DatabaseGateway db;

    public Referral createReferral(Patient patient, String referringPhysician, ReferralType referralType, String requestedSpecialty, Professional requestedProfessional, String clinicalReason, String priority) throws SQLException {
        validateReferral(patient, referringPhysician, referralType, requestedSpecialty, requestedProfessional, clinicalReason, priority);
        int id = db.addReferral(patient.getId(), referringPhysician, referralType.name(), requestedSpecialty, requestedProfessional == null ? null : requestedProfessional.getId(), clinicalReason, priority, ReferralStatus.ACTIVE.name());
        if (id < 1) {
            throw new SQLException("Could not save the referral.");
        }
        Referral referral = new Referral(id, patient, referringPhysician, referralType, requestedSpecialty, requestedProfessional, clinicalReason, priority, ReferralStatus.ACTIVE);
        patient.addReferral(referral);
        return referral;
    }

    private Patient findPatient(Clinic clinic, int id) {
        for (Patient patient : clinic.getPatients()) {
            if (patient.getId() == id) {
                return patient;
            }
        }
        return null;
    }

    private Professional findProfessional(Clinic clinic, int id) {
        for (Professional professional : clinic.getProfessionals()) {
            if (professional.getId() == id) {
                return professional;
            }
        }
        return null;
    }

    private void validateReferral(Patient patient, String referringPhysician, ReferralType referralType, String requestedSpecialty, Professional requestedProfessional, String clinicalReason, String priority) {
        if (patient == null || patient.getId() <= 0) {
            throw new IllegalArgumentException("A registered patient is required.");
        }
        if (referringPhysician == null || referringPhysician.isBlank()) {
            throw new IllegalArgumentException("A referring physician is required.");
        }
        if (referralType == null || referralType == ReferralType.NONE) {
            throw new IllegalArgumentException("Invalid referral type.");
        }
        if (referralType == ReferralType.SPECIALITY && (requestedSpecialty == null || requestedSpecialty.isBlank())) {
            throw new IllegalArgumentException("A requested specialty is required.");
        }
        if (referralType == ReferralType.PHYSICIAN && (requestedProfessional == null || requestedProfessional.getId() <= 0)) {
            throw new IllegalArgumentException("A registered professional is required.");
        }
        if (clinicalReason == null || clinicalReason.isBlank()) {
            throw new IllegalArgumentException("A clinical reason is required.");
        }
        if (priority == null || priority.isBlank()) {
            throw new IllegalArgumentException("A priority is required.");
        }
    }

    public void loadReferrals(Clinic clinic) throws SQLException {
        for (ReferralRow row : db.findAllReferrals()) {
            Patient patient = findPatient(clinic, row.patientId());
            if (patient == null) {
                throw new IllegalStateException("Patient not found for referral " + row.id());
            }
            boolean alreadyPresent = patient.getReferrals().stream().anyMatch(r -> r.getId() == row.id());
            if (alreadyPresent) {
                continue;
            }
            Professional professional = null;
            if (row.requestedProfessionalId() != null) {
                professional = findProfessional(clinic,row.requestedProfessionalId());
                if (professional == null) {
                    throw new IllegalStateException("Professional not found for referral "+ row.id());
                }
            }
            Referral referral = new Referral(row.id(), patient, row.referringPhysician(), ReferralType.valueOf(row.referralType()), row.requestedSpecialty(), professional, row.clinicalReason(), row.priority(), ReferralStatus.valueOf(row.status()));
            patient.addReferral(referral);
        }
    }
    public void updateReferralStatus(Referral referral, ReferralStatus status) throws SQLException {
        if (referral == null || referral.getId() <= 0) {
            throw new IllegalArgumentException("A registered referral is required.");
        }
        if (!referral.getPatient().getReferrals().contains(referral)) {
            throw new IllegalArgumentException("The referral does not belong to this patient.");
        }
        if (referral.getStatus() != ReferralStatus.ACTIVE) {
            throw new IllegalStateException("Only active referrals can be updated.");
        }
        if (status != ReferralStatus.COMPLETED && status != ReferralStatus.CANCELLED) {
            throw new IllegalArgumentException("Invalid referral status transition.");
        }
        if (!db.updateReferralStatus(referral.getId(), status.name())) {
            throw new SQLException("Could not update the referral status.");
        }
        referral.setStatus(status);
    }
}