# VPMS — Vehicle Parking Management System

A Java 21, Maven, JavaFX and MySQL college project. This milestone supplies the
application foundation; parking operations and authentication come next.

See [confirmed requirements and delivery scope](docs/REQUIREMENTS.md) for the
20 October 2026 deadline and remaining acceptance work.

## Quick start

From the existing repository root (the directory containing `pom.xml`):

```powershell
mvn clean verify
mvn javafx:run
```

The screen opens without MySQL credentials. Enter a registration number and choose
a vehicle category to try validation. The optional database button checks connectivity
and schema version without writing data.

See [Windows setup and milestone commit](docs/SETUP.md) for JDK/Maven configuration,
private database settings, schema installation and verification steps.

## Project structure

```text
pom.xml                              Java 21 build, JavaFX, JDBC driver, JUnit
config/database.properties.example   Safe configuration template
src/main/java/com/vpms/
  Launcher.java                      Application entry point
  VpmsApplication.java               Initial JavaFX screen
  model/                             Abstract Vehicle + three subclasses + enum
  config/                            Environment/local-file configuration
  db/                                Connection factory and manual health check
  controller/                        Reserved for screen controllers
  service/                           Reserved for authenticated workflows
  dao/                               Reserved for persistence adapters
src/main/resources/com/vpms/          Future FXML, CSS and images
src/test/java/com/vpms/               Unit tests; no database required
database/                            Existing schema, seed, checks and access role
docs/SETUP.md                        Installation and validation guide
```

Vehicle categories match the database: `TWO_WHEELER`, `LIGHT_FOUR_WHEELER` and
`HEAVY_FOUR_WHEELER`. Registration numbers normalize to 4–20 uppercase ASCII letters
or digits. Spaces and hyphens are removed. Fees belong to location-specific rate
versions captured by parking sessions, so vehicle classes do not hardcode rates.

Future work: authenticate ADMIN/EMPLOYEE users, build location-aware services and
DAOs, implement check-in/check-out through the existing stored procedures, and then
add billing, fines, payments and reports. Seed accounts with NULL password hashes
must remain unable to log in. See [database design](database/README.md).

## Build notes

This is a non-modular Maven application. Run with `mvn javafx:run`; the ordinary
JAR is not a bundled desktop installer and cannot be launched with `java -jar` yet.
JavaFX native libraries and dependencies are resolved by Maven; a separate JavaFX
SDK is unnecessary. Dependencies are pinned in `pom.xml` for repeatable builds.

References: [OpenJFX Maven setup](https://openjfx.io/openjfx-docs/#maven),
[JavaFX Maven plugin](https://github.com/openjfx/javafx-maven-plugin),
[MySQL Connector/J](https://dev.mysql.com/doc/connector-j/en/).
