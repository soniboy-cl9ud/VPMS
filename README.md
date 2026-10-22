# VPMS — Vehicle Parking Management System

**Version 1.0.0** · Java 21 · JavaFX · Maven · MySQL 8.4 · Schema 1.2.0

A desktop college project for managing parking across multiple locations. The final
release provides a compact dashboard, searchable/filterable slot lists, clear status
badges and forms that keep the selected-slot workflow easy to follow.

## Features

- Admin/Employee login, local password setup and location-based access.
- Select an available slot, enter a registration and assign the vehicle.
- Select an occupied slot, review the estimate and confirm checkout.
- Saved bills, partial/full Cash/UPI/Card collection records and receipts.
- A 12-hour parking limit, then INR 50 per started extra hour, added to normal fees.
- Manual fines, Employee waiver requests and Admin approval/rejection with reasons.
- Admin-only vehicle history across locations, slot management, reports and CSV export.
- Shared vehicle catalogue, preserved history and audit records in MySQL.

The presentation layout targets **40 two-wheeler, 20 light four-wheeler and 10 heavy
four-wheeler slots per location**, including occupied, overdue and maintenance cases.
Existing custom/used slots are retained, so capacity can exceed 70. Registrations
such as `DL08SA4101` and `DL03CT7301` are **fictional examples in realistic formats**.
They do not identify verified real vehicles.

## Run

From the existing repository root containing `pom.xml`:

```powershell
mvn clean verify
mvn javafx:run
```

Select Java 21 and configure private `config/database.properties` using the
[Windows setup guide](docs/SETUP.md). Do not commit credentials. On first use, expand
**Setup & connection** on the sign-in screen to configure application passwords.
Use application credentials to sign in; MySQL owner credentials are only for setup.

**Upgrading from 0.9.0:** close VPMS, follow the [final release instructions](docs/FINAL_RELEASE.md)
to rename existing tracked sample registrations, then restart. Schema stays at 1.2.0;
do not recreate the database or rerun seed scripts. Fresh presentation setup uses
the new registrations automatically. [Reports and capacity setup](docs/REPORTS.md)
explains how to add the larger sample layout if it has not already been installed.

## Guides

| Topic | Guide |
|---|---|
| Setup, private connection settings | [Windows setup](docs/SETUP.md) |
| Authentication and password setup | [Login](docs/LOGIN.md) |
| Parking arrival and departure | [Check-in](docs/CHECKIN.md), [checkout](docs/CHECKOUT.md) |
| Parking limit and fines | [Overstay](docs/OVERSTAY.md), [fines and waivers](docs/FINES.md) |
| Collections and vehicle search | [Payments](docs/PAYMENTS.md), [vehicle history](docs/VEHICLE_HISTORY.md) |
| Capacity and reporting | [Slot management](docs/SLOTS.md), [reports](docs/REPORTS.md) |
| Data model | [Core ERD](docs/ERD.md), [database design](database/README.md) |
| Scope, final update and observed tests | [Requirements](docs/REQUIREMENTS.md), [final release](docs/FINAL_RELEASE.md), [verification](docs/VERIFICATION.md) |

## Structure

```text
pom.xml                              Java 21, JavaFX, JDBC driver and JUnit
config/database.properties.example   Safe configuration template
src/main/java/com/vpms/
  Launcher.java / VpmsApplication.java   Application entry and lifecycle
  model/                             Vehicle hierarchy and domain records
  config/ / db/                      Private configuration and connections
  controller/                        JavaFX screens and presentation helpers
  service/                           Authentication and scoped workflows
  dao/                               Prepared queries and procedure calls
src/main/resources/com/vpms/          Application styling
src/test/java/com/vpms/               Unit, JDBC and desktop checks
database/                            Schema, migrations, sample setup and checks
docs/                                Setup, workflows, ERD and verification
```

`Vehicle` is abstract, with `TwoWheeler`, `LightFourWheeler` and `HeavyFourWheeler`
subclasses. Registrations normalize to 4–20 uppercase ASCII letters/digits; spaces
and hyphens are removed. Location rates and overstay terms are captured at entry,
so later rate changes do not rewrite existing visits. MySQL procedures validate
permissions and save operational changes with their audit records atomically.

Payments record collections received externally; there is no payment gateway.
Locations share one local database; independent-server synchronization is outside
this college-project scope. The ordinary Maven JAR is not a bundled installer;
launch with `mvn javafx:run`. JavaFX dependencies are resolved by Maven.
