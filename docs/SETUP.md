# Windows setup

The current application now opens a sign-in screen. Once the database connection
is configured, follow [application password setup and dashboard verification](LOGIN.md).
The current application requires schema 1.2.0. Existing schema 1.1.0 installations
should follow [the slot management upgrade](SLOTS.md); do not recreate the database.
If still on schema 1.0.0, install [the overstay upgrade](OVERSTAY.md) first.
Payments and Admin vehicle search remain available. Restart the
application and follow [payments](PAYMENTS.md) / [vehicle history](VEHICLE_HISTORY.md).
Open **Fines & waivers** after restarting and
follow the [multi-account fine/waiver guide](FINES.md).

Version 0.9.0 adds Admin reports and CSV export on schema 1.2.0. Follow
[REPORTS.md](REPORTS.md) to load the additive 40/20/10 presentation layout and
mixed parking/financial examples, then demonstrate the final feature workflows.

Version **1.0.0** finishes UI polish and realistic sample registrations. Existing
0.9.0 users should follow [FINAL_RELEASE.md](FINAL_RELEASE.md); no new schema migration
is needed. Expand **Setup & connection** on the sign-in screen for setup tools.

## 1. Use the existing repository

```powershell
Set-Location 'C:\AKSHIT_PERSONAL\PROJECTS\VPMS\VPMS'
git rev-parse --show-toplevel
git status --short --branch
```

`pom.xml`, `README.md`, `src`, `config`, `docs` and `database` belong directly in
this root. Do not create another VPMS folder, clone again, run `git init`, or use a
Maven archetype here. When integrating a prepared foundation folder manually, copy
its **contents** into this root. Retain the existing `.git` directory. Review any
existing file before replacing it. Keep local configuration private.

## 2. Confirm Java 21 and Maven

```powershell
java -version
mvn -version
```

Both must report Java 21. Maven 3.9+ is sufficient; the installed Maven 3.10 works.
If this terminal still finds the Oracle Java 8 launcher or cannot find Maven, set
these paths for the current PowerShell session (adjust if installed elsewhere):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot'
$env:Path = "$env:JAVA_HOME\bin;C:\Tools\apache-maven-3.10.0\bin;$env:Path"
java -version
mvn -version
```

For a persistent fix, change JAVA_HOME and the Java/Maven Path entries through
Windows Environment Variables, then open a fresh terminal. Do not replace the
entire system Path. In an IDE, open `pom.xml` as a Maven project and choose JDK 21
for both the project and Maven runner.

## 3. Build and run before configuring MySQL

```powershell
mvn clean verify
mvn javafx:run
```

The first build downloads Maven plugins and dependencies and requires internet.
Expected: BUILD SUCCESS, all unit tests pass, then a VPMS sign-in window opens.
The database-check button is available before login. After password setup and login,
the dashboard supports [slot-first vehicle assignment](CHECKIN.md). Assigning a valid
registration saves a real parking session; invalid input is rejected.
Close the window to end the run.
The GUI needs an interactive Windows desktop; unit tests do not.

## 4. Install or verify the database

Use the existing [database instructions](../database/README.md) for MySQL 8.4.
Running the Windows service alone does not install the VPMS schema.
For a **fresh, empty development database only**, execute in MySQL Workbench:

1. `database/schema.sql`
2. `database/seed_data.sql`
3. `database/test_queries.sql`
4. Optionally `database/access_control.sql` to create the runtime role.
5. If using that role, `database/runtime_health_check_grant.sql` grants it SELECT
   on installation metadata for the foundation health check.

6. Install migration `001_overstay.sql`, then `002_slot_management.sql` from
   `database/migrations/`. See [slot upgrade details](SLOTS.md).

These baseline scripts are not repeatable migrations. If the schema is already installed, inspect
`schema_version` instead of rerunning schema/seed scripts. Never drop an existing
database as a troubleshooting shortcut. Provision a separate runtime login and
grant its role according to `access_control.sql`; use the schema-owner account only
for installation. Do not put the runtime password into committed SQL.

## 5. Configure the connection privately

```powershell
Copy-Item config\database.properties.example config\database.properties
notepad config\database.properties
```

Perform the copy only if the private file does not already exist. Enter your local
runtime username and password in the editor; do not send them in chat. The app reads
this file relative to the repository root. Java properties use backslash escaping:
write a literal backslash as `\\`. The file is UTF-8. It is excluded from Git and
is outside application resources, so Maven does not package it in the JAR.

Alternatively supply `VPMS_DB_URL`, `VPMS_DB_USER`, and `VPMS_DB_PASSWORD` through
your private run environment. Environment variables override individual file
settings, including empty values. `.env` files are not loaded automatically.
Do not put passwords on command lines or in screenshots. No credentials are built in.

The default URL targets `localhost:3306/vpms`, with UTC conversion and connection/
socket timeouts. Keep credentials in their separate settings, never in the URL.
No SSL or public-key authentication options are weakened by the template. For
authentication/TLS errors, check the runtime account and MySQL connector settings.

Run `mvn javafx:run` and press **Check database connection**. Expected: connected
with schema 1.2.0 available. This reads `schema_version` only and verifies neither
all tables nor procedure permissions. It does not authenticate a human VPMS user.
The window deliberately shows a generic failure message to avoid leaking connection
details. Check service availability, port/schema, runtime SELECT permission, local
file location and credentials privately if it fails.

Each JDBC connection uses auto-commit, UTC and strict SQL mode, matching the existing
database contract. Future operational writes must use `CallableStatement` with the
stored procedures. Those procedures own their transactions; do not wrap CALLs in an
outer Java transaction. Use prepared statements for future parameterized reads.

## 6. Review and commit the foundation

```powershell
git status --short
git check-ignore config/database.properties
git diff --check
git diff -- README.md .gitignore
mvn clean verify
git add pom.xml README.md .gitignore src config/database.properties.example docs/SETUP.md database
git diff --cached --stat
git diff --cached --check
git status --short
```

Inspect the staged source locally before committing. Only the `.example` file should
be staged under config; no passwords, private settings or `target` build output.
Database files should match the reviewed database design. When satisfied:

```powershell
git commit -m "Add Java 21 Maven JavaFX foundation and vehicle hierarchy"
git push origin main
```

The current application provides login, location-scoped check-in/checkout and saved
parking bills. Follow [LOGIN.md](LOGIN.md) to configure application passwords,
[CHECKIN.md](CHECKIN.md) for slot assignment and [CHECKOUT.md](CHECKOUT.md) for departure
and bill viewing. Payment collection, fine/waiver screens and reports come next.
