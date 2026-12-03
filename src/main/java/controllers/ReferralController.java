package controllers;

import domain.Patient;
import domain.Professional;
import domain.Referral;
import domain.ReferralType;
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
}