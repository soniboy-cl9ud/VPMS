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

## Login milestone interactive follow-up

The password-update query was tested with a JDBC stand-in; it was **not executed
against the user's live database**. No application-user hashes were changed by this
work. The user subsequently provisioned the application passwords, demonstrated
the real Admin dashboard and confirmed that both employee location restrictions
work through the application on 19 October 2026.

These login test results do not establish completion of later parking, financial
or reporting requirements.

## Slot-assignment milestone 0.3.0

The assignment build passed **50 tests, 0 failures, 0 errors, 0 skipped** with both
opt-in desktop/database checks enabled. This includes seven check-in service tests,
four callable-statement/retry tests and a second live database test, in addition to
the earlier coverage. The desktop smoke workflow now covers selecting an available
slot, refusing a disabled slot, invalid registration, a raced slot rejection,
successful assignment, receipt/fine warning, refreshed occupancy and disabled
navigation while a write is in progress. Its synthetic dashboard screenshot was
visually checked.

The live CALL test verifies that the runtime account can invoke `sp_check_in` and
that cross-location employee access is rejected with SQLSTATE 45000. It confirms
unchanged parking-session and audit counts afterward. The restricted runtime role
requires Connector/J's `noAccessToProcedureBodies=true`, which is set in Java; no
database grants were expanded. Additional reads verify cross-location fine warnings.

Successful assignments in automated tests use synthetic repositories/JDBC stand-ins.
No successful test entry was inserted into the user's live database. The first
successful real assignment remains an interactive acceptance step described in
[CHECKIN.md](CHECKIN.md). Checkout, payment, fine/waiver and report screens remain
future work.
