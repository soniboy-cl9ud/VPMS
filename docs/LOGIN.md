# Admin/Employee login and parking dashboard

The login milestone adds application authentication, password provisioning and
slot visibility. The current version also supports [vehicle-to-slot assignment](CHECKIN.md).
Checkout and saved bills are now available through the [checkout workflow](CHECKOUT.md).
Payments, fines/waivers, slot management and Admin reports are available in the final release.
The existing database schema and seed data remain compatible; do not reinstall them.

## Start

Close any old VPMS window, then run from the existing repository root:

```powershell
mvn clean verify
mvn javafx:run
```

Keep `config/database.properties` set to the existing **vpms_app** runtime account.
Do not replace it with MySQL root credentials. The runtime role requires the grants
already described in [SETUP.md](SETUP.md), including schema metadata SELECT access.

## Create application passwords

The three seeded application accounts have NULL hashes, so none can sign in until
you set their passwords. Their names and access are:

| Application username | Role | Seeded location access |
|---|---|---|
| `admin` | ADMIN | All locations |
| `campus.staff` | EMPLOYEE | College Main Gate / CAMPUS |
| `market.staff` | EMPLOYEE | City Market Parking / MARKET |

1. On the sign-in screen expand **Setup & connection**, then select **Set up application passwords**.
2. Enter the MySQL schema-owner username (normally `root`) and its password.
3. Select the application username, starting with `admin`.
4. Choose and confirm a new application password: at least 12 characters and no
   more than 72 UTF-8 bytes. For ordinary ASCII characters, bytes equal characters.
5. Select **Set application password**. Wait for the success message.
6. Repeat for the two employees if you want to demonstrate their scoped dashboards.
7. Select **Back to sign in**, then use the application username and its new password.

This is the only setup action that uses a database administrator connection. It
updates only `password_hash` for an existing active user through a prepared statement.
It neither creates users nor changes roles, assignments or parking history. The
owner credentials are entered in masked fields and are not saved to disk or logs.
No runtime UPDATE grant is added. Changing a password here replaces the previous
hash, so use this screen deliberately for setup or an administrator reset.

Passwords are salted bcrypt (`$2b$`, cost 12), provided by Bouncy Castle 1.86.
Plaintext is not stored in MySQL. Password fields and temporary character buffers
are cleared after submission. The JVM/JavaFX may retain temporary String objects
until garbage collection; this desktop app does not promise complete memory erasure.
The implementation uses the library's [OpenBSDBCrypt API](https://downloads.bouncycastle.org/java/docs/bcprov-jdk18on-javadoc/org/bouncycastle/crypto/generators/OpenBSDBCrypt.html).

## What to demonstrate

- Sign in as `admin`: both seeded locations appear. Select each and inspect the
  slot list, categories and AVAILABLE/OCCUPIED/DISABLED counts.
- With the unchanged seed, CAMPUS has four slots: three available and one occupied.
  MARKET has four slots: three available and one disabled.
- Log out. The sign-in screen is blank and the previous dashboard is removed.
- Sign in as `campus.staff`: only CAMPUS appears.
- Sign in as `market.staff`: only MARKET appears.
- Try a wrong password: login fails without disclosing whether the user exists,
  is disabled or has an unconfigured password.
- Use Refresh to reload current assignments and slots. A user disabled after login
  cannot reload dashboard data. Assignment/role changes are read from the database.
- The assignment form uses the selected slot's category to validate and save the
  vehicle registration. See CHECKIN.md before testing an actual entry.

Passwords are case-sensitive. Usernames follow the existing MySQL username column's
case-insensitive collation. There is no role selector on login: role and user ID
come from the database, and dashboard queries are scoped by that authenticated ID.
All database work and bcrypt operations run off the JavaFX application thread.
Callbacks from a previous screen or slot selection cannot repopulate a logged-out
dashboard or replace a newer slot selection.

## Tests

`mvn clean verify` runs the unit tests without requiring a running database or desktop.
The following opt-in checks need a desktop and/or the **seeded accounts and historical bills**:

```powershell
mvn "-Dvpms.db.tests=true" verify
mvn "-Dvpms.ui.tests=true" verify
```

Database checks use the private runtime configuration. They read data and verify
that unassigned-location check-in/checkout CALLs are rejected before any record is changed.
They also read/recover an existing bill without performing another checkout. They
do not provision passwords or create/close live test visits. UI checks use synthetic records and passwords,
exercise setup/sign-in, role-specific dashboards and logout during an in-flight read,
and save synthetic screenshots under ignored `target/ui-smoke/`.

If running tests from another working copy, use
`"-Dvpms.config=C:\path\to\private\database.properties"` to point to the private
settings file without copying it. Never put actual passwords in Maven arguments.

## Limits

This is the local college-project architecture described in the database README.
The shared desktop DB account can read user hashes, and a modified client could
impersonate an actor. A future untrusted multi-client deployment needs a server
that holds DB credentials and independently authenticates every request. This
milestone does not implement persistent sessions, online password recovery, a
lockout policy or server authentication. Logout clears the application's session;
an already displayed screen remains a snapshot until refreshed or logged out.
