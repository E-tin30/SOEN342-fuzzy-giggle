package controllers;

import domain.Clinic;
import domain.Patient;
import domain.Professional;
import domain.Referral;
import domain.ReferralType;
import domain.Service;

import lombok.RequiredArgsConstructor;
import services.ReferralService;

import java.sql.SQLException;
import java.util.List;

@RequiredArgsConstructor
public class ReferralController {
    private final ReferralService referralService;

    public Referral makeReferral(Patient patient, String referringPhysician, ReferralType referralType, String requestedSpecialty, Professional requestedProfessional, String clinicalReason, String priority) throws SQLException {
        return referralService.createReferral(patient, referringPhysician, referralType, requestedSpecialty, requestedProfessional, clinicalReason, priority);
    }

    public List<Referral> getPatientReferrals(Patient patient) {
        if (patient == null) {
            throw new IllegalArgumentException("Patient can't be null");
        }
        return List.copyOf(patient.getReferrals()); //Returned an IMMUTABLE list of referrals
    }

    public List<Referral> getEligibleReferrals(Clinic clinic, Patient patient, Service service) {
        return getPatientReferrals(patient).stream()
                .filter(referral -> referral.getId() > 0)
                .filter(referral -> referral.getPatient() == patient)
                .filter(referral -> clinic.getProfessionals().stream().anyMatch(professional -> referral.isEligibleFor(professional, service)))
                .toList();
    }
}