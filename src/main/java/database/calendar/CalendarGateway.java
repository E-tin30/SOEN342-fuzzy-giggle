package database.calendar;

import database.rows.CalendarAppointmentRow;

import java.util.List;

public interface CalendarGateway {
    byte[] generate(String calendarName, List<CalendarAppointmentRow> appointments);
}