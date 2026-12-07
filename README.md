# SOEN342-fuzzy-giggle: Appointment Tracking System

A console application for managing clinic appointments, built for SOEN 342. Clinic staff and physicians can register patients and professionals, manage availabilities, book and manage appointments, handle referrals and a waitlist, and export appointments as iCalendar data. All data is stored in a local SQLite database.

## Team Members
- Ethan Elkaim 403114328
- Zayden Kung’u 40311065
- Adrian Charbonneau 40310777

## Features

**Clinic staff menu**
1. Search for a patient (first name, last name, RAMQ number, phone number or date of birth)
2. Book an appointment (with referral check for services that require one)
3. Search for availability (by service, professional and date range)
4. Make availability for a professional (with daily, weekly or monthly repetition)
5. Import availabilities from CSV
6. Export availabilities to CSV
7. Register a patient
8. Register a professional (and the services they offer)
9. Add a resource (room, equipment or role)
10. Manage the waitlist (add, view, change priority, remove, find waitlisted patients for an opening)
11. Export to calendar (`.ics`) for a patient, a professional or a referral type
12. Manage appointments (confirm, register patient arrival, cancel, reschedule)
13. Exit

**Physician menu**
1. Add availabilities for yourself
2. Refer a patient
3. Manage appointments (update notes, complete an appointment)
4. Export to calendar
5. Manage referrals (complete or cancel)
6. Exit

## Tech Stack
- Java 21
- Maven
- SQLite (`sqlite-jdbc`)
- iCal4j (iCalendar export)
- Lombok

## Requirements
- JDK 21
- Maven 3.8+

## Building and Running

The application must be started from the project root, because the database folder (`data/`) and the sample CSV are resolved relative to the working directory.

**IntelliJ IDEA (recommended):**
1. Open the project as a Maven project.
2. Enable annotation processing (Settings > Build, Execution, Deployment > Compiler > Annotation Processors), which Lombok needs.
3. Run the `AppointmentTrackingSystem` class (`src/main/java/AppointmentTrackingSystem.java`).

**Command line (macOS/Linux):**
```bash
mvn -q compile
mvn -q dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt
java -cp "target/classes:$(cat /tmp/cp.txt)" AppointmentTrackingSystem
```
On Windows, use `;` instead of `:` as the classpath separator.

On startup, choose a user type (Authorized Clinic Staff or Physician) and follow the numbered menus.

## Database
`data/app.db` is created automatically on first run and is not tracked in git. The system starts fresh, with no patients, services, resources or professionals. Load initial data through the menu, for example by importing `sample-availabilities.csv` (staff option 5). To start from scratch, delete `data/app.db`.

Tables: `professional`, `availability`, `patient`, `service`, `professional_service`, `resource`, `service_resource`, `waitlist_entry`, `appointment`, `referral`, `clinic`.

## Importing availabilities
Staff menu option 5 imports availabilities from a CSV file. A sample file is included. Use the following when asked for the path:

`sample-availabilities.csv`

The expected header and column order is:

```
first_name,last_name,title,specialization,date,start,end,is_booked
```

- `date` is `yyyy-mm-dd`, `start` and `end` are `hh:mm`, and `is_booked` is `true` or `false`.
- Professionals that do not exist yet are created automatically.
- Invalid or duplicate lines are skipped and reported in the console.

Option 6 exports the current availabilities in the same format.

## Project Structure
```
src/main/java
├── AppointmentTrackingSystem.java   entry point and console menus
├── controllers/                     handle user requests and delegate to services
├── services/                        business logic (booking, waitlist, referrals, CSV, calendar export)
├── domain/                          domain model (Patient, Professional, Appointment, Availability, ...)
│   └── pattern/                     availability repetition patterns (daily, weekly, monthly)
├── database/                        SQLite access (DatabaseGateway, row records)
│   └── calendar/                    iCal4j calendar gateway
└── utils/                           console printing helpers
diagrams/                            design artifacts (see below)
sample-availabilities.csv            sample data for the CSV import
```

## Diagrams
All design artifacts are in the `diagrams/` folder:
- Use case model and fully dressed critical use cases
- Domain model
- Class diagram
- Interaction and sequence diagrams (request appointment, search availability, make availability, get patient records, iCalendar export)
- System operations and operation contracts
- OCL constraints (`OCL.txt`)

## Assumptions

**Users.** We have assumed based on the specifications that only authorized clinic staff and professionals (physicians) have access to the system. Patients must go through clinic staff. We also assume that the person using the system is the person they say they are, since there is no authentication implemented (the user type and physician are picked from a menu).

**Correct use by staff.** The system is operated by trusted users acting in good faith, so we assume:
- Staff do not intentionally book the same patient with different professionals at overlapping times. Availability checks cover professionals and resources only.
- Appointment statuses are moved forward in the expected order (pending, confirmed, checked in, completed), and completed appointments are not cancelled or reverted.
- Dates and times entered for bookings and rescheduling are in the future.

**Known limitations.**
- If the application is closed in the middle of making a waitlist offer, that entry can stay in the `OFFERED` state and will not be considered for later openings.
- `ClinicLoader` keeps track of the availabilities it has already loaded in memory for the current run, so availabilities that are deleted and recreated directly in the database may not sync until the application is restarted.