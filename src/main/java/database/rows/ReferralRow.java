package database.rows;

public record ReferralRow(
        int id,
        int patientId,
        String referringPhysician,
        String referralType,
        String requestedSpecialty,
        Integer requestedProfessionalId,
        String clinicalReason,
        String priority,
        String status
) {}
