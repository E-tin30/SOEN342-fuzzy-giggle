package database.rows;

public record AvailabilityRow(int professionalId, String firstName, String lastName, String title,
                              String specialization, String date, String start, String end, boolean isBooked) {}
