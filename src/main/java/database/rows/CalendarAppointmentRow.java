package database.rows;

import domain.ReferralType;

import java.time.LocalDateTime;

//exposes only necessary information for exporting to calendar feature, ignoring sensitive information
public record CalendarAppointmentRow(int id, LocalDateTime start, LocalDateTime end, String professional, ReferralType referralType) {}
