package database.calendar;

import database.rows.CalendarAppointmentRow;
import net.fortuna.ical4j.data.CalendarOutputter;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.property.Uid;
import net.fortuna.ical4j.model.property.XProperty;
import utils.ConsolePrinter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZoneId;
import java.util.List;

public class ICal4jCalendarGateway implements CalendarGateway {

    private static final ZoneId ZONE = ZoneId.of("America/Toronto");

    @Override
    public byte[] generate(String calendarName, List<CalendarAppointmentRow> appointments) {
        Calendar calendar = new Calendar()
                .withProdId("-//Clinic//Appointments//EN")
                .withDefaults()
                .withProperty(new XProperty("X-WR-CALNAME", calendarName))
                .getFluentTarget();

        for (CalendarAppointmentRow a : appointments) {
            VEvent event = new VEvent(
                    a.start().atZone(ZONE).toInstant(),
                    a.end().atZone(ZONE).toInstant(),
                    titleFor(a));
            event.add(new Uid("appt-" + a.id() + "@clinic.ca"));
            calendar.add(event);
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            new CalendarOutputter().output(calendar, out);
            return out.toByteArray();
        } catch (IOException e) {
            ConsolePrinter.error("Could not generate .ics file.");
            throw new CalendarExportException("Could not generate .ics file", e);
        }
    }

    private String titleFor(CalendarAppointmentRow a) {
        if (a.referralType() != null) {
            return "Appointment for referral type " + a.referralType();
        }
        if (a.professional() != null) {
            return "Appointment with " + a.professional();
        }
        return "Appointment";
    }
}
