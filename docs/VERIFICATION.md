# Login milestone verification — 19 October 2026

Observed with Java 21, Maven 3.10.0 and the existing seeded MySQL 8.4 VPMS database.
The tested build version is `0.2.0-SNAPSHOT`.

## Automated result

`clean verify` with both opt-in database and desktop checks enabled completed with
**BUILD SUCCESS: 38 tests, 0 failures, 0 errors, 0 skipped**.

| Test group | Count | Evidence |
|---|---:|---|
| Configuration | 5 | Environment precedence, missing settings, redaction, URL validation |
| Vehicles | 15 | Category polymorphism, normalization, invalid plates and boundaries |
| Authentication | 6 | Success, bad credentials, NULL hashes, disabled users, buffer clearing |
| Dashboard service | 4 | Assigned locations, denied locations, inactive sessions, claimed roles |
| Password hashing | 3 | Random salts, correct/wrong passwords, unsupported hashes, byte limits |
| Password provisioning | 3 | Validation, prepared bcrypt update and resource closure, runtime-account rejection |
| Live MySQL reads | 1 | Both Admin locations, each employee's assignment, cross-site denial, seeded slot states |
| JavaFX smoke workflow | 1 | Setup screen, login failure/success, role dashboards, location switch, logout during pending read |

The database integration check used the existing private runtime settings and made
only SELECT queries. It verified CAMPUS's four slots (one occupied) and MARKET's
four slots (one disabled), and confirmed that claiming an ADMIN role in an employee
identity does not bypass database assignment checks. No database passwords, hashes,
private settings or administrator credentials were printed.

The desktop check used a synthetic backend and synthetic passwords. Its login,
setup and dashboard screenshots were inspected for layout. Screenshots are generated
under ignored `target/ui-smoke/`. The UI test's JavaFX classpath warning is expected
in this non-modular test harness; the workflow completed successfully.

## Still requires the user's interactive check

The password-update query was tested with a JDBC stand-in; it was **not executed
against the user's live database**. No application-user hashes were changed by this
work. Use the setup screen with the MySQL schema-owner credentials to provision
`admin`, `campus.staff` and `market.staff`, then demonstrate actual sign-in, switching
locations and logout against MySQL using [LOGIN.md](LOGIN.md).

Parking check-in/out, billing, payment, fine/waiver and reporting UI workflows remain
future work. These test results do not establish completion of those requirements.
