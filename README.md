# VPMS — Vehicle Parking Management System

A Java 21, Maven, JavaFX and MySQL college project. The current milestone adds
Admin/Employee login, local password setup and a location-scoped slot dashboard
with persistent vehicle-to-slot assignment.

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

See [Windows setup and milestone commit](docs/SETUP.md) for JDK/Maven configuration,
private database settings, schema installation and verification steps.

## Project structure

```text
pom.xml                              Java 21 build, JavaFX, JDBC driver, JUnit
config/database.properties.example   Safe configuration template
src/main/java/com/vpms/
  Launcher.java                      Application entry point
  VpmsApplication.java               JavaFX application lifecycle
  model/                             Abstract Vehicle + three subclasses + enum
  config/                            Environment/local-file configuration
  db/                                Connection factory and manual health check
  controller/                        Login, password setup and dashboard screens
  service/                           Authentication, passwords and scoped reads
  dao/                               Prepared JDBC queries and credential records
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

Check-in now uses the existing stored procedure, authenticated actor and selected
slot category. Future work: checkout, billing, fines, payments and reports.
See [database design](database/README.md).

## Build notes

This is a non-modular Maven application. Run with `mvn javafx:run`; the ordinary
JAR is not a bundled desktop installer and cannot be launched with `java -jar` yet.
JavaFX native libraries and dependencies are resolved by Maven; a separate JavaFX
SDK is unnecessary. Dependencies are pinned in `pom.xml` for repeatable builds.

References: [OpenJFX Maven setup](https://openjfx.io/openjfx-docs/#maven),
[JavaFX Maven plugin](https://github.com/openjfx/javafx-maven-plugin),
[MySQL Connector/J](https://dev.mysql.com/doc/connector-j/en/).
