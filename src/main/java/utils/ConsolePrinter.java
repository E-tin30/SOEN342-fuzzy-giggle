package utils;

import domain.Appointment;
import domain.Availability;
import domain.Patient;
import domain.Professional;
import domain.Resource;
import domain.Service;
import domain.WaitlistEntry;
import domain.Referral;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

public class ConsolePrinter {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    public static void greeting() {
        System.out.println("""
                Welcome to the Appointment Tracking System!
                """);
    }

    public static void goodbye() {
        System.out.println("""
                
                Thanks for using the Appointment Tracking System and have a nice day!
                """);
    }

    public static void error(String message) {
        System.out.println("\n" + message + "\n");
    }

    public static void printUserSelectionMenu() {
        System.out.println("""
                What user are you?
                1. Authorized Clinic Staff
                2. Physician
                """);
    }

    public static void printPhysicianSelectionMenu() {
        System.out.println("""
                Are you already in the system?
                1. Yes
                2. No
                """);
    }

    public static void printMainMenu() {
        System.out.print("""
                What would you like to do?
                1. Search for a patient
                2. Book an appointment
                3. Search for availability
                4. Make availability for a professional
                5. Import availabilities from CSV
                6. Export availabilities from CSV
                7. Register a patient
                8. Register a professional
                9. Add a resource
                10. Manage the waitlist
                11. Export to Calendar
                12. Manage appointments
                13. Exit
                Enter the number of the option you want and press enter: 
                """);
    }

    public static void printPhysicianMenu() {
        System.out.print("""
                
                What would you like to do?
                1. Add availabilities for yourself
                2. Refer a patient
                3. Manage appointments
                4. Export to calendar
                5. Manage referrals
                6. Exit
                Enter the number of the option you want and press enter: 
                """);
    }

    public static void printSearchCriterion(){
        System.out.print("""
                
                What would you like to search by?
                1. First name (partial is fine)
                2. Last name (partial is fine)
                3. Insurance (RAMQ) number
                4. Phone number
                5. Date of birth
                6. Back to main menu
                Enter the number of the option you want and press enter: 
                """);
    }

    // printing helpers

    private static String hm(LocalTime time) {
        return time.format(TIME_FORMAT);
    }

    private static String day(LocalDate date) {
        return date.toString();
    }

    private static String name(Professional p) {
        return p.getTitle() + " " + p.getFirstName() + " " + p.getLastName();
    }

    public static void printPatient(Patient p) {
        System.out.println(p.getFirstName() + " " + p.getLastName()
                + " | " + p.getPhoneNumber()
                + " | RAMQ: " + (p.getRamq() == null ? "-" : p.getRamq()));
    }

    public static void printPatients(List<Patient> patients) {
        if (patients.isEmpty()) {
            System.out.println("\nNo patients found.\n");
            return;
        }
        System.out.println();
        for (int i = 0; i < patients.size(); i++) {
            System.out.print((i + 1) + ". ");
            printPatient(patients.get(i));
        }
        System.out.println();
    }

    public static void printServices(List<Service> services) {
        System.out.println();
        for (int i = 0; i < services.size(); i++) {
            Service s = services.get(i);
            String needs = s.getRequiredResources().isEmpty() ? ""
                    : " [needs: " + s.getRequiredResources().stream().map(Resource::getName).collect(Collectors.joining(", ")) + "]";
            System.out.println((i + 1) + ". " + s.getName()
                    + " - " + s.getDurationMinutes() + " min"
                    + (s.requiresReferral() ? " (referral required)" : "")
                    + needs);
        }
        System.out.println();
    }

    public static void printProfessionals(List<Professional> professionals) {
        System.out.println();
        for (int i = 0; i < professionals.size(); i++) {
            Professional p = professionals.get(i);
            System.out.println((i + 1) + ". " + name(p) + " (" + p.getSpecialization() + ")");
        }
        System.out.println();
    }

    public static void printAvailabilities(List<Availability> availabilities, int minutes) {
        System.out.println();
        for (int i = 0; i < availabilities.size(); i++) {
            Availability a = availabilities.get(i);
            System.out.println((i + 1) + ". " + name(a.getProfessional())
                    + " (" + a.getProfessional().getSpecialization() + ")"
                    + " | " + day(a.getDate())
                    + " | " + hm(a.getStart()) + " - " + hm(a.getEnd())
                    + " | earliest start: " + hm(a.firstFit(minutes)));
            for (Appointment booked : a.getAppointments()) {
                System.out.println("      already booked: " + hm(booked.getStart()) + " - " + hm(booked.getEnd()));
            }
        }
        System.out.println();
    }

    public static void printAppointment(Appointment a) {
        System.out.println("\nAppointment requested (" + a.getStatus() + ")");
        System.out.println("  Patient:      " + a.getPatient().getFirstName() + " " + a.getPatient().getLastName());
        System.out.println("  Professional: " + name(a.getProfessional()));
        System.out.println("  Service:      " + a.getService().getName());
        System.out.println("  When:         " + day(a.getDate()) + ", " + hm(a.getStart()) + " - " + hm(a.getEnd())
                + " (" + a.getDurationMinutes() + " min)");
        System.out.println("  Clinic:       " + a.getClinic().getName() + ", " + a.getClinic().getLocation());
        if (a.getReferral() != null) {
            System.out.println("  Referral:     " + a.getReferral().getReferringPhysician());
        }
        System.out.println();
    }

    public static void printAppointments(List<Appointment> appointments) {
        if (appointments.isEmpty()) {
            System.out.println("\nNo appointments found.\n");
            return;
        }
        System.out.println();
        for (int i = 0; i < appointments.size(); i++) {
            Appointment a = appointments.get(i);

            System.out.println((i + 1) + ". "
                    + a.getPatient().getFirstName() + " "
                    + a.getPatient().getLastName()
                    + " | " + name(a.getProfessional())
                    + " | " + a.getService().getName()
                    + " | " + day(a.getDate())
                    + " | " + hm(a.getStart())
                    + " - " + hm(a.getEnd())
                    + " | " + a.getStatus());
        }
        System.out.println();
    }

    public static void printWaitlist(List<WaitlistEntry> entries) {
        if (entries.isEmpty()) {
            System.out.println("\nThe waitlist is empty.\n");
            return;
        }
        System.out.println();
        for (int i = 0; i < entries.size(); i++) {
            WaitlistEntry w = entries.get(i);
            String target = w.getProfessional() != null
                    ? name(w.getProfessional())
                    : w.getSpecialization() + " (any professional)";
            String dates = w.getDateRange() == null
                    ? "any date"
                    : day(w.getDateRange().from()) + " to " + day(w.getDateRange().to());
            System.out.println((i + 1) + ". [priority " + w.getPriority() + "] "
                    + w.getPatient().getFirstName() + " " + w.getPatient().getLastName()
                    + " | " + w.getPatient().getPhoneNumber()
                    + " | " + target
                    + " | " + dates
                    + " | " + w.getStatus());
        }
        System.out.println();
    }

    public static void printReferral(Referral referral) {
        System.out.println("\nReferral successfully created!");
        System.out.println("  Referral ID:          "
                + referral.getId());
        System.out.println("  Patient:              "
                + referral.getPatient().getFirstName()
                + " " + referral.getPatient().getLastName());
        System.out.println("  Referring physician:  "
                + referral.getReferringPhysician());
        System.out.println("  Referral type:        "
                + referral.getReferralType());
        if (referral.getRequestedSpecialty() != null) {
            System.out.println("  Requested specialty:  "
                    + referral.getRequestedSpecialty());
        }
        if (referral.getRequestedProfessional() != null) {
            System.out.println("  Requested physician:  "
                    + name(referral.getRequestedProfessional()));
        }
        System.out.println("  Clinical reason:      "
                + referral.getClinicalReason());
        System.out.println("  Priority:             "
                + referral.getPriority());
        System.out.println("  Status:               "
                + referral.getStatus());
        System.out.println();
    }

    public static void printReferrals(List<Referral> referrals) {
        if (referrals.isEmpty()) {
            System.out.println("\nNo referrals found.\n");
            return;
        }
        System.out.println();
        for (int i = 0; i < referrals.size(); i++) {
            Referral referral = referrals.get(i);
            String target = referral.getRequestedProfessional() != null
                    ? name(referral.getRequestedProfessional())
                    : referral.getRequestedSpecialty();
            System.out.println((i + 1) + ". "
                    + "Referral #" + referral.getId()
                    + " | From: " + referral.getReferringPhysician()
                    + " | To: " + target
                    + " | Priority: " + referral.getPriority()
                    + " | " + referral.getStatus());
        }
        System.out.println();
    }
}
