package database.rows;

public record ServiceRow(String name, String specialization, boolean requiresReferral, int durationMinutes) {}