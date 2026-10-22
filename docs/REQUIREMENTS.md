# VPMS requirements and delivery scope

Confirmed by Akshit on 19 October 2026. Delivery deadline: **20 October 2026
(Asia/Calcutta)**. Requirements describe the intended delivery, not completed work.

## Source ownership

The [VPMS repository](https://github.com/soniboy-cl9ud/VPMS) owns application code,
database scripts, requirements and implementation verification. SoniBrain/SBOS
holds the project registry, current state, tasks, durable decisions and reusable
lessons, linking here rather than maintaining a second full specification.

## Required environment

- Java 21 and JavaFX for the desktop application.
- Maven 3.10.0 for the development environment; Java dependencies are declared in
  [pom.xml](../pom.xml).
- MySQL 8.4 and JDBC for persistence.
- VS Code and Git for development and version control.

See [setup](SETUP.md) for configuration and [database design](../database/README.md)
for the detailed data model, business rules and installation sequence.

## Required behavior

- Demonstrate OOP with an abstract `Vehicle` and three concrete subclasses:
  `TwoWheeler`, `LightFourWheeler` and `HeavyFourWheeler`. Show encapsulation,
  inheritance, abstraction and polymorphic behavior. Location-specific fees belong
  to session/rate data rather than hardcoded vehicle-class prices.
- Authenticate employee and admin roles, applying role and location permissions.
- Manage parking slots and parking sessions, including check-in and check-out.
- Add an Admin-only slot-management screen for creating category-specific slots
  per location and enabling/disabling them. Retain used slots and their history;
  the seeded four slots per location are sample capacity, not a limit. This is
  implemented in version 0.8.0; see [slot management](SLOTS.md).
- Calculate parking fees and record payments, fines and outstanding balances.
- For mall-style parking, default to a 12-hour limit followed by INR 50 per started
  extra hour in addition to normal parking fees (confirmed 20 October 2026). Capture
  the policy at entry, preserve pre-policy visits, show overdue occupancy, and save
  the final automatic fine once at checkout. See [overstay policy](OVERSTAY.md).
- Allow an employee to request a fine waiver and an admin to approve or reject it;
  an employee cannot approve their own requested waiver through the employee role.
- Simulate multiple named locations in one local database, with shared vehicle
  history across those locations. This does not require independent installations
  or real network synchronization.
- Provide an Admin-only full-license-plate lookup of all recorded visits across
  locations, including current parking, location/slot, entry/exit, staff and financial
  details (confirmed 21 October 2026). Employees cannot use the vehicle history search.
- Provide reports covering visits/occupancy, charges, receipts, fines, waivers and
  amounts due, consistent with the database reporting contract.

## Delivery evidence and acceptance

Baseline commit `c7aabb4` adds the Java 21/Maven/JavaFX foundation, vehicle hierarchy,
configuration handling, optional JDBC health check, database scripts and unit tests.
The current login milestone adds bcrypt application password provisioning,
Admin/Employee authentication and a location-scoped slot dashboard with refresh
and logout. The subsequent [assignment milestone](CHECKIN.md) adds selected-slot
check-in. The [checkout milestone](CHECKOUT.md) adds confirmed departure and persistent
parking bills. The [overstay milestone](OVERSTAY.md) adds overdue visibility and
automatic recurring-interval fine calculation. Version 0.6.0 adds [payment collection
and receipts](PAYMENTS.md) and [admin-only global vehicle history](VEHICLE_HISTORY.md).
Version 0.7.0 adds [manual fine issue and employee-requested/Admin-decided waivers](FINES.md).
Version 0.8.0 adds [Admin slot management](SLOTS.md). Version 0.9.0 adds
[Admin reporting, CSV export and the larger presentation layout](REPORTS.md),
completing the agreed feature implementation. The final 1.0.0 milestone finishes visual polish and sample-label refinement;
no further feature phase is planned. Owner execution of the label upgrade and
review of the newly polished screens remain local presentation steps.
On 22 October 2026 the user chose approximately 40 two-wheeler, 20 light four-wheeler
and 10 heavy four-wheeler slots with mixed demo states. The implementation applies
that capacity per existing location, preserving custom slots and earlier records.

On 19 October 2026 local inspection confirmed Temurin 21.0.12.1, Maven 3.10.0,
MySQL Server 8.4.11 with the MySQL84 service running, VS Code 1.142.0 and Git
2.55.0.windows.2. The inherited shell selects Oracle Java 8 and does not expose
Maven on PATH; select the installed Java 21 and Maven paths as described in setup.
Subsequent setup verified schema 1.0.0, both SQL assertion PASS messages and the
JDBC connection using private runtime settings. See [login verification](VERIFICATION.md)
for milestone test results and the remaining interactive acceptance checks.

On 22 October 2026 the user confirmed that all features work as intended and
requested final UI polish. Version 1.0.0 supplies that polish and realistic sample
labels; see [FINAL_RELEASE.md](FINAL_RELEASE.md). The following feature acceptance
items reflect that user confirmation and recorded automated verification:

- [x] Verify schema installation and the database assertions in a suitable local
  development database; verify the JDBC health check with private configuration.
- [x] Implement and exercise employee/admin authentication and authorization.
- [x] Exercise slot selection, check-in/out, fees, payments and balances through
  the application, including rejected operations.
- [x] Exercise employee-requested/admin-approved waivers, including rejection and
  permission checks.
- [x] Demonstrate cross-location vehicle history and reconcile report totals.
- [x] Run the unit suite and demonstrate the JavaFX workflows interactively.

Build/test results must be recorded as observed. Unit tests do not establish GUI,
database installation or end-to-end workflow acceptance. Credentials, private
database configuration, generated binaries and build output do not belong in Git.
