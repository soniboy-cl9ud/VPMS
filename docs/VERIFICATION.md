# VPMS milestone verification

Latest: corrected release **1.0.0** passed **155 tests, 0 failures, 0 errors,
0 skipped** on **23 October 2026 at 00:21 IST**, including checkout reachability and
mouse-wheel scrolling regression checks. See the correction section at the end.
Earlier sections retain their milestone observations and then-pending status.

## Login milestone — 19 October 2026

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
successful real assignment was subsequently confirmed by the user through the
application. Checkout was the next milestone; financial/reporting completion was
not established by these assignment tests.

## Checkout and saved bills — 20 October 2026

Build `0.4.0-SNAPSHOT` passed **78 tests, 0 failures, 0 errors, 0 skipped** with both
database and desktop opt-ins enabled. New coverage includes ten started-hour/decimal
billing checks, twelve checkout-service checks, four callable-statement/retry checks
and two additional live database tests.

The JavaFX workflow covers occupied-slot preview, explicit confirmation, rejected
checkout, disabled navigation during writes, final unpaid bill display, freed-slot
availability and reopening that bill after logout. Preview, bill and freed-slot
screenshots use synthetic data and were visually checked. Receipt layout was then
improved and the desktop check passed again.

Live MySQL checks read a known historical bill and its actual paid/due balance,
deny cross-location bill/visit access and recover an already closed visit's bill
without issuing another checkout. An unauthorized `sp_check_out` CALL is rejected
with SQLSTATE 45000; bill/audit counts remain unchanged afterward. Existing JDBC
permission tests now tolerate changing live occupancy instead of requiring the
initial seed occupancy.

Successful new checkout transactions in automated tests use a synthetic backend
or JDBC stand-in. No active user vehicle was checked out by the tests. The first
successful real checkout/bill was subsequently confirmed by the user. Payment
collection, fine/waiver screens and reports remain future work.

## Overstay milestone — 20 October 2026

Build `0.5.0-SNAPSHOT` passed **94 tests, 0 failures, 0 errors, 0 skipped** with
desktop, database and overstay opt-ins enabled. The database checks used a fresh,
isolated MySQL 8.4.11 instance with networking disabled, accessed over a unique
Windows named pipe using a generated runtime account. The user's MySQL84 database
and private runtime settings were not changed.

SQL assertions passed for baseline seed totals and permission rejections, repeated
migration, preservation of legacy visits/money, eight duration boundaries, rejection
of duplicate checkout, slot release, entry-time policy snapshots, custom intervals,
fine payment/waiver balance, legacy exemption, unique automatic fine enforcement,
transaction rollback on a fine failure and automatic-fine audit entries.

Java checks cover exact 12/13-hour and microsecond boundaries, custom decimal
rates/intervals, legacy exemption, combined parking/fine preview, fine paid/waived/due
mapping, permission filtering, overdue occupancy and combined bill status. The
synthetic JavaFX workflow includes an overdue preview, final separate fine, combined
amount due and freed slot, alongside earlier login/assignment/checkout scenarios.
Overstay preview and bill screenshots were visually inspected.

The migration still needs to be run by the user with the schema-owner password on
the existing database. The upgraded application's real login, new-entry policy and
legacy exemption require interactive acceptance afterward; see [OVERSTAY.md](OVERSTAY.md).

## Payments and admin vehicle history — 21 October 2026

Build `0.6.0-SNAPSHOT` passed **117 tests, 0 failures, 0 errors, 0 skipped**, including
desktop, database, overstay and payment/history opt-ins. A separate fresh MySQL
8.4.11 process with networking disabled and a unique named pipe hosted every
successful automated financial write. The user's existing database was not charged,
waived, reseeded or migrated by these tests. The live connection/schema 1.1.0 check
had already passed; this release needs no additional schema changes.

New service checks cover partial/full payment, paid-target retry, overpayment,
unchanged request payload, lost COMMIT response, unavailable recovery reads, confirmed
receipt IDs despite detail/cleanup failure, definite rejection, local recovery-save
failure, money/reference validation and current location permissions. File journal
checks verify persistence across instances, refusal to overwrite an unresolved
request, request-specific cleanup and malformed-file rejection.

Real JDBC checks cover Cash, UPI and Card records, separate fine/parking ledgers,
partial/full settlement, persistent receipts, two simultaneous identical-key calls
producing one receipt/audit row, competing different-key payments not overpaying a
bill, denied cross-site collection and protected retry-key lookup. History checks
verify multi-location visits, staff, bills, fines, receipts and waivers, an active
visit, no matches, employee/forged-admin rejection and inactive-admin rejection.

The synthetic desktop workflow covers invalid money/reference input, a double-click
during a held write, uncertain response and same-key recovery, partial Cash followed
by Card settlement, direct collection of an unpaid overstay fine after parking is
paid, UPI fine settlement, refreshed paid bill, saved receipts after logout, normalized
Admin search across two locations, stale search response after Clear, and absence of
the history tab on Employee dashboards. Payment and history screenshots were
visually inspected; generated evidence stays under ignored target/.

Interactive acceptance on the real application remains: record an actual received
payment for a known unpaid test bill and reopen its receipt; search a known plate
as Admin; verify the history tab is absent for an Employee. See [PAYMENTS.md](PAYMENTS.md)
and [VEHICLE_HISTORY.md](VEHICLE_HISTORY.md). Manual fine issuance, employee waiver
requests/admin decisions and consolidated operational reports are future screens.

## Manual fines and waivers — 22 October 2026

Build `0.7.0-SNAPSHOT` passed **137 tests, 0 failures, 0 errors, 0 skipped** with all
database/desktop/financial opt-ins enabled. New coverage comprises fourteen fine
service tests, six isolated MySQL tests and an expanded synthetic desktop workflow.
Schema 1.1.0 and existing runtime grants remain sufficient. No successful automated
fine, waiver or payment was written to the user's live database.

Service checks cover accessible visit selection, amount/reason validation, confirmed
IDs and single-match recovery after a lost fine response, no automatic replay of an
unknown issue, pending-request recovery, one-pending-request rejection, request limits,
Employee-only requests, Admin-only decisions, self-approval after a role change,
partial/full approval, rejection, repeat-decision recovery and current-balance checks.

Real JDBC checks verify original fine preservation, fine/request/decision audit rows,
partial approval followed by payment, full approval, rejection, duplicate pending
request recovery, rejection of excessive approval after a payment, cross-site access,
inactive users, employee/forged-admin decisions and promoted-requester self-approval.
Concurrent requests create only one pending request. Concurrent payment/approval
cannot make paid plus waived exceed the original fine.

The desktop check issues a synthetic INR 500 fine, checks required reasons, the
uncertain-issue review hold and write/navigation locking, submits an Employee request
for INR 300, rejects excessive approval, approves INR 200 as Admin, rejects a later
INR 100 request, then pays the remaining INR 300 through Payments. It verifies
persisted cross-login state and final original/paid/waived/due values. Fine/waiver
screenshots, including scrolled form and decision details, were visually inspected.

The user confirmed the prior payment/history milestone works. Interactive acceptance
of the new fine/waiver screens remains after restart; see [FINES.md](FINES.md).
Admin slot management is confirmed remaining scope, alongside consolidated reports
and final UI/testing/setup preparation.

## Slot management milestone — 22 October 2026

The prepared slot-management sources passed **146 tests, 0 failures, 0 errors,
0 skipped** using the isolated MySQL runner with every integration/desktop option
and `-Dtest=*Test` enabled. The source suite completed at 00:40 IST; the Maven
release version was then advanced from 0.7.0-SNAPSHOT to 0.8.0-SNAPSHOT.

Migration 002 was applied twice in the disposable database. Five new database
checks cover canonical per-location codes, duplicate recovery and concurrency,
category conflicts, current/inactive Admin permissions, denied runtime table writes,
disabled-entry rejection, occupied maintenance, retained visits and checkout into
a disabled slot. Four service checks cover normalization/validation, forged roles,
location scope, safe errors and no automatic replay after a lost response.

The JavaFX smoke flow adds C-05, disables it, enables it, rejects an invalid code,
and verifies Employees have no Slot management tab. The new screen screenshot was
visually inspected. Existing payment, waiver, history and checkout checks still pass.

The user's actual MySQL84 database was not migrated or used for these writes.
Before interactive acceptance, close VPMS and follow [SLOTS.md](SLOTS.md) to install
migration 002 as the schema owner. Then confirm a new slot appears under Parking
slots, disable/re-enable it and check out any existing vehicle normally. Reports
and final UI/demo preparation remain.

## Feature-complete reports and demo layout — 22 October 2026

Version 0.9.0 passed **155 tests, 0 failures, 0 errors, 0 skipped** with all JavaFX,
JDBC, overstay, payment, fine, slot and report integration options enabled in the
isolated runner. The first full passing suite completed at 00:56 IST. Report screen
snapshots were inspected; a small label-height correction keeps wrapped caveats
readable. Final installed-source verification is recorded below after integration.

Four report database checks use dedicated synthetic sites, with events exactly at
IST midnight and one microsecond before it. They confirm daily entry/exit/closing
occupancy, separately dated bill/fine/payment/approval events, partial payments and
waivers without join multiplication, collections by method/purpose, current debt
independent of date filters, all-site consistency, current overdue/maintenance
counts, rejected non-Admin/inactive accounts and no writes while reporting.

Four report service checks verify the inclusive IST-to-UTC range, range and identity
validation, future-date rejection and forwarding the original Admin/filter. The
CSV check verifies separate ledger sections, exact money, quoting and spreadsheet
formula-text escaping. The expanded JavaFX check generates selected/all-site reports,
checks rows and summaries, enables export only for a loaded report, clears stale
results on filter changes, rejects invalid ranges and hides Reports from Employees.
The native save-dialog interaction remains a manual presentation acceptance step.

The additive demo script was run twice against the isolated database. Assertions
confirm at least 40/20/10 slots per seeded location, 40 new active examples, ten new
maintenance cases, four overdue examples, a shared plate across two locations and
no duplicate slots/sessions/payments/audit entries on repetition. Existing test
custom slots remain; the campus layout therefore exceeds 70 in that fixture rather
than deleting or repurposing existing slots to force an exact capacity.

No project data or private settings were copied into the disposable test server.
The real MySQL84 database still requires the user to run the additive demo setup
with their schema-owner credentials; no database setup is claimed complete until
that command succeeds. Reports need no schema migration beyond 1.2.0. Existing
requirements are implemented; final UI polish, local dataset installation, report
export and presentation acceptance remain. See [REPORTS.md](REPORTS.md).

Final installed-source verification completed at **00:58 IST on 22 October 2026**:
**155 tests passed, 0 failures, 0 errors, 0 skipped**, followed by successful
`0.9.0-SNAPSHOT` packaging. The isolated runner was invoked from the real repository,
with the strengthened reserved-demo-plate check and corrected wrapped-label heights.
Final report screenshots were inspected. The normal MySQL84 service/data remained
untouched; all mutating verification stayed inside the disposable named-pipe server.

## Final UI and realistic sample labels — 22 October 2026

Final installed-source verification finished at **11:44:08 IST** using Java 21,
Maven and the isolated MySQL runner: **155 tests passed, 0 failures, 0 errors,
0 skipped**, followed by successful `vpms-1.0.0.jar` packaging. All JDBC/desktop/
financial/report integration options were enabled. No live project data or private
connection settings were used by the disposable named-pipe database.

The desktop workflow exercises the existing login, assignment, checkout, payments,
vehicle history, fines/waivers, slot management and reports with the final layouts.
New assertions cover a 70-slot view, category/status/code filtering, overdue and
disabled results, whole-location counts during filtering and disabled-slot assignment
protection. At a 940×680 window the assignment action and refresh-status line remain
within the visible scene. Selected-tab sizing avoids space inherited from longer
pages. Empty receipt/history/bill detail panes are hidden until content exists.
Normal and compact parking layouts, login, collections, history, fines, maintenance
and report snapshots were visually inspected; synthetic screenshots stay in ignored
`target/ui-smoke/`. Compiled display text was checked for accidental encoding errors.

SQL assertions verify fresh realistic sample registrations, repeat-safe expanded
setup, and the legacy rename across bikes, cars, heavy vehicles, partial-payment
examples and shared cross-location history. A conflicting registration rejects the
entire rename without partial updates/audit rows. Applying the finalizer twice keeps
vehicle/history/financial links and produces one rename audit per changed identity;
rerunning expanded setup after renaming does not change financial records.

The user confirmed all preceding features work as intended before this final polish.
The new sample-label script has been verified only in the disposable database; the
user must run it as owner on the existing database using [FINAL_RELEASE.md](FINAL_RELEASE.md).
That owner-run local update and the final restart/presentation review are not assumed
complete. Credentials/private settings are preserved and excluded from Git. Schema
remains 1.2.0; no business tables or records were deleted for this release.

## Checkout visibility and scrolling correction — 23 October 2026

The user reported that checkout could not be used and the interface would not
scroll. Reproduction against the original 1.0.0 layout confirmed that the enabled
confirmation button was clipped by the nested TabContentRegion after the preview
loaded. The compact selected-tab size had been cached for the earlier short state;
content-height changes did not invalidate that preferred size. The enclosing page
therefore could not scroll far enough to reveal the clipped control.

The previous UI smoke test called Button.fire() directly, which could complete a
checkout even when the button was inaccessible on screen. The new regression check
failed on the original layout with `checkout-confirm is clipped by TabContentRegion`.
It now checks enabled/visible geometry against every ancestor clip and the window,
not just whether the action handler runs.

The corrected tab helper observes selected-content layout/bounds and content
replacement, detaching listeners on selection changes. Dynamic preview/detail and
wrapped-text changes therefore recalculate the preferred height. Dashboard pages
retain their natural content height with scrollbars as needed; the sign-in page
retains its centered layout. Wrapped checkout status messages also retain their
preferred height.

The expanded synthetic desktop flow checks normal/legacy-exempt and overdue
checkout at 940×680 and 1136×839 window sizes. Compact previews must create actual
scroll overflow, and a mouse-wheel ScrollEvent must change the page's vertical
position. The confirmation must be reachable after scrolling. The flow then confirms
checkout, opens the saved bill, releases the occupied slot, and continues through
payments, fines/waivers, history, slot management, reports and role/logout checks.
Normal/overdue compact and standard screenshots were visually inspected.

Final installed-source verification completed at **00:21:01 IST on 23 October
2026**: **155 tests passed, 0 failures, 0 errors, 0 skipped**, followed by successful
`vpms-1.0.0.jar` packaging. The full runner enabled all JDBC, financial, report,
slot-management, overstay and desktop options in a disposable MySQL instance.
The SQL assertions also passed. Compiled classes were checked to confirm the new
layout helper and regression checks were present.

The working MySQL84 project database and private configuration were not used for
mutating tests. No schema/data upgrade is needed for this UI correction. Close the
old running window and restart with `mvn clean javafx:run`. At the user's explicit
request, the existing `v1.0.0` tag is replaced to identify the corrected commit;
main retains the original release as an ancestor.
