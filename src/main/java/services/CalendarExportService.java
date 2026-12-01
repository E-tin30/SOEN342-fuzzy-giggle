package services;

import database.rows.CalendarAppointmentRow;
import lombok.RequiredArgsConstructor;
import database.calendar.CalendarGateway;

import java.util.List;

@RequiredArgsConstructor
public class CalendarExportService {

    private final CalendarGateway gateway;

    public byte[] export(String calendarName, List<CalendarAppointmentRow> appointments) {
        return gateway.generate(calendarName, appointments);
    }
}
