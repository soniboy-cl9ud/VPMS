# VPMS — Vehicle Parking Management System

A Java 21, Maven, JavaFX and MySQL college project. The current milestone adds
Admin/Employee login, local password setup and a location-scoped slot dashboard
with persistent vehicle-to-slot assignment, checkout and saved parking bills.
The current overstay milestone adds a 12-hour limit and INR 50 per started extra
hour, separate from normal parking charges. The previous upgrade is the
[overstay database migration](docs/OVERSTAY.md); current upgrade instructions are below.

Version 0.6.0 adds **Payments** (Cash/UPI/Card records, partial/full settlement,
saved receipts and recovery of interrupted requests) and an **Admin-only Vehicle
history** search across all locations. Existing schema 1.1.0 needs no further upgrade.

Version 0.7.0 adds **Fines & waivers**: authorized staff can issue manual fines,
Employees can request reductions, and a different Admin can approve fully/partially
or reject with reasons. Fine balances, decisions and audit history persist. See
[fine and waiver workflows](docs/FINES.md). This release also uses schema 1.1.0.

Version 0.8.0 adds **Admin-only Slot management**: create category-specific slots
per location and enable/disable them for maintenance. Occupied disabled slots
retain their visits and can check out normally. **Before starting this version,
install schema 1.2.0 using [the slot upgrade instructions](docs/SLOTS.md).**

Version 0.9.0 completes the agreed feature set with **Admin reports**, date/location
filters, daily activity, collection breakdowns, current debt/occupancy and CSV export.
The additive presentation setup expands each demo site toward **40 bike / 20 light
car / 10 heavy vehicle slots**, with available, occupied, overdue and maintenance
examples. **Follow [reports and demo setup](docs/REPORTS.md) to load the larger
layout.** Reports use existing schema 1.2.0; no further migration is required.
Final visual polish and presentation acceptance remain.

See [confirmed requirements and delivery scope](docs/REQUIREMENTS.md) for the
20 October 2026 deadline and remaining acceptance work.

## Quick start

From the existing repository root (the directory containing `pom.xml`):

```powershell
mvn clean verify
mvn javafx:run
```

The sign-in screen opens without connecting automatically. On first use, select
**Set up application passwords** and follow [login setup](docs/LOGIN.md). The database
button checks connectivity and schema version without writing data. After signing
in, select an AVAILABLE slot, enter the vehicle registration and select **Assign
slot**. The slot becomes occupied after MySQL confirms the new parking session.
See [slot assignment and capacity](docs/CHECKIN.md).
For departure, select an OCCUPIED slot, review the vehicle and estimate, then
**Confirm checkout**. The saved charge opens under **Parking bills** and the slot
is freed. See [checkout and billing](docs/CHECKOUT.md).
Overdue visits show a fine estimate; checkout saves the automatic fine and bill
atomically. See [overstay policy and upgrade](docs/OVERSTAY.md).
Select a bill and **Collect payment**, or open **Payments**. Admins can open
**Vehicle history** and search a full plate. See [payments](docs/PAYMENTS.md) and
[admin vehicle history](docs/VEHICLE_HISTORY.md).

See [Windows setup and milestone commit](docs/SETUP.md) for JDK/Maven configuration,
private database settings, schema installation and verification steps.

## Project structure

```text
pom.xml                              Java 21 build, JavaFX, JDBC driver, JUnit
config/database.properties.example   Safe configuration template
src/main/java/com/vpms/
  Launcher.java                      Application entry point
  VpmsApplication.java               JavaFX application lifecycle
  model/                             Vehicles, users, locations, visits and bills
  config/                            Environment/local-file configuration
  db/                                Connection factory and manual health check
  controller/                        Login, setup, parking and bill screens
  service/                           Authentication, scoped workflows and billing
  dao/                               Prepared queries and parking procedure calls
src/main/resources/com/vpms/          Application CSS and future resources
src/test/java/com/vpms/               Unit tests and opt-in database/UI checks
database/                            Existing schema, seed, checks and access role
docs/SETUP.md                        Installation and validation guide
```

Vehicle categories match the database: `TWO_WHEELER`, `LIGHT_FOUR_WHEELER` and
`HEAVY_FOUR_WHEELER`. Registration numbers normalize to 4–20 uppercase ASCII letters
or digits. Spaces and hyphens are removed. Fees belong to location-specific rate
versions captured by parking sessions, so vehicle classes do not hardcode rates.

Admin accounts see all locations; employees see only their current assignments.
Roles and location access are checked in MySQL for every dashboard read. Disabled
users cannot log in or reload dashboard data. Passwords use salted bcrypt at cost
12; NULL, plaintext and unsupported hashes cannot enable login. No passwords are
shipped. See [login setup and verification](docs/LOGIN.md).

Check-in and checkout use the existing stored procedures and authenticated actor.
The database calculates the final bill with the captured rate and started-hour policy.
Remaining work: final visual polish and presentation acceptance; agreed workflows are implemented.
See [database design](database/README.md).

## Build notes

This is a non-modular Maven application. Run with `mvn javafx:run`; the ordinary
JAR is not a bundled desktop installer and cannot be launched with `java -jar` yet.
JavaFX native libraries and dependencies are resolved by Maven; a separate JavaFX
SDK is unnecessary. Dependencies are pinned in `pom.xml` for repeatable builds.

References: [OpenJFX Maven setup](https://openjfx.io/openjfx-docs/#maven),
[JavaFX Maven plugin](https://github.com/openjfx/javafx-maven-plugin),
[MySQL Connector/J](https://dev.mysql.com/doc/connector-j/en/).
