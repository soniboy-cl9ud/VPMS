# VPMS database v1.0

The original schema remains the 1.0.0 baseline. Current Java versions require
the additive [overstay migration](migrations/001_overstay.sql), then
[slot-management migration](migrations/002_slot_management.sql), reaching schema 1.2.0.
Existing users: follow [upgrade instructions](../docs/SLOTS.md), without rerunning
the baseline or seed. Defaults are 12 hours and INR 50 per started extra hour.
New sessions snapshot the location policy; pre-migration sessions are exempt.
Automatic fines, their audit records and checkout commit or roll back together.
The fine ledger remains separate from parking bills and supports existing payments
and waivers. The old seed/test scripts below describe baseline installation.

One Java/JDBC desktop application, one MySQL database, multiple named demo parking locations. This is a local simulation, with one shared vehicle catalogue and history; it does not connect independent installations. Money is INR throughout. Use MySQL 8.4 LTS; the minimum is 8.0.16 because older versions do not enforce CHECK constraints.

## Install and demo

Run these files in order using MySQL Workbench (execute the entire script), or the `mysql` client's `SOURCE` command:

1. `schema.sql` — tables, views, transactional operations.
2. `seed_data.sql` — run once in an empty schema, on or after 16 October 2026 UTC.
3. `test_queries.sql` — seed assertions, seven rejection tests, history and reports.
4. `access_control.sql` — optional runtime role; provision a separate local login as described in that file.

These are fresh-install scripts, not repeatable migrations. No file drops existing business tables. DDL auto-commits in MySQL; if installation fails halfway, investigate in a disposable development database before rerunning. Never rerun seed on a populated database. Keep these four SQL files under version control; use new numbered migrations for later changes. Do not commit passwords, database dumps with personal data, or local connection settings.

Seed passwords are NULL, so the Java login must refuse them. Set a real encoded Argon2id or bcrypt hash using a setup tool before enabling a demo login. Never compare or store plaintext passwords. The seed operations run as the schema owner, not through application authentication.

## ER relationships

```mermaid
erDiagram
    APP_USER ||--o{ USER_LOCATION : assigned
    PARKING_LOCATION ||--o{ USER_LOCATION : permits
    PARKING_LOCATION ||--o{ PARKING_SLOT : contains
    VEHICLE_CATEGORY ||--o{ VEHICLE : classifies
    VEHICLE_CATEGORY ||--o{ PARKING_SLOT : accepts
    PARKING_LOCATION ||--o{ PARKING_RATE : prices
    VEHICLE_CATEGORY ||--o{ PARKING_RATE : priced_for
    VEHICLE ||--o{ PARKING_SESSION : visits
    PARKING_SLOT ||--o{ PARKING_SESSION : records
    PARKING_RATE ||--o{ PARKING_SESSION : snapshots
    PARKING_SESSION ||--o| PARKING_BILL : billed_once
    PARKING_SESSION ||--o{ FINE : incurs
    PARKING_BILL o|--o{ PAYMENT : receives
    FINE o|--o{ PAYMENT : receives
    FINE ||--o{ WAIVER_REQUEST : reviewed
    APP_USER ||--o{ AUDIT_LOG : acts
```

Each payment references exactly one parking bill **or** fine. A bill exists exactly once after checkout through the supported write API. Staff also reference sessions, fines, requests, decisions and receipts via their respective actor foreign keys. Sessions hold location/category directly for reporting; composite foreign keys guarantee their slot and rate belong to that same location/category.

## Tables and responsibilities

| Table | Purpose |
|---|---|
| `parking_location` | Named location, address, timezone and active flag |
| `app_user`, `user_location` | Login identity, ADMIN/EMPLOYEE role, employee location assignments |
| `vehicle_category`, `vehicle` | Three categories; one normalized plate record across all locations |
| `parking_slot` | Category-specific slot, enabled flag; occupancy is derived |
| `parking_rate` | Append-only rate versions by location/category/effective time |
| `parking_session` | Immutable entry snapshot and one-way checkout, actors, slot history |
| `parking_bill` | One checkout charge with billed hours and final fee |
| `fine` | Original assessed amount and reason, attached to a visit |
| `waiver_request` | Employee proposal, final admin decision and approved amount |
| `payment` | Partial/full receipts with a retry key and manual payment reference |
| `audit_log` | Operational actions, responsible user, time and JSON details |
| `schema_version` | Installation version; future migrations should extend this |

## Integrity and policy

**Enforced by table constraints:** unique normalized plate; valid category and actors; one currently active session per vehicle across the database; one active occupant per slot; correct slot/rate location and category; nonnegative chronology; one bill per session; positive amounts; exactly one payment target; unique receipt request key; one pending waiver per fine; internally consistent decision fields. Foreign keys use RESTRICT by default: no cascading deletion of history.

**Enforced by procedures and the restricted runtime role:** location access; category match at entry; enabled slot and active location; no overlapping vehicle/slot history; applicable rate snapshot; single checkout and fee calculation; payments within the remaining balance; admin-only decisions; no self-approval; approved waiver within both the requested amount and current unpaid fine; every successful operational mutation gets an audit row in the same transaction. Requests reserve no money, so a later payment can reduce what may be approved. An excessive approval is rejected for the admin to revise or reject. Multiple sequential partial waivers are allowed, but never beyond the remaining fine.

Use `sp_record_payment` and `sp_decide_waiver` for every financial write. Both serialize on the same fine row; bill payments serialize on the bill row. READ COMMITTED ensures balances are read after waiting for that lock. Entry serializes on the slot then vehicle; unique active keys are an additional guard. Retry an entire failed CALL on deadlock/lock timeout with a short bounded retry policy. Configuration is owner-only setup in v1; keep plates/categories, slots, locations, used rates, bills, payments, fines and decided requests immutable thereafter. Disable users/slots instead of deleting them. Any later runtime configuration editor needs its own checked, audited procedures.

The schema owner can bypass procedural rules. Do not use that account for Java. There are deliberately no generic update/delete permissions, direct fine reductions, invoice edits, receipt edits, refunds, reservations, slot moves, or cancellation flows. Operational corrections require a separately designed adjustment workflow in a later version. Audit records are append-only to the runtime account, not tamper-proof against the database owner.

**Billing:** one hour minimum; round elapsed time up to started hours using microseconds. Zero minutes → 1 hour; exactly 60 minutes → 1; 60 minutes plus one microsecond → 2. Final fee = billed hours × rate captured at entry. A later rate change never reprices an existing visit. No grace period, daily cap, tax or dynamic pricing. Amounts use DECIMAL, never floating point. Paid/waived/due status is derived from original amounts and ledger records, not separately stored mutable status flags. Exit frees the slot even if a bill or fine remains unpaid. Warn on all outstanding fines at entry; do not automatically block entry or exit.

**Roles:** ADMIN may operate all locations, approve/reject waivers and search global vehicle history. EMPLOYEE may check in/out, issue fines, collect payments and request waivers only at assigned locations. Requests must be submitted by an employee, and an approver must be a different active admin. Employee financial screens show assigned-location records and the existing all-location outstanding-fine warning, while the full vehicle history search is Admin-only. Fine payments are collected under the fine's originating location; cross-site collection is outside v1.

The 0.6.0 application adds payment collection and saved receipts using the existing
procedure, with no additional migration. Its license-plate vehicle history search
is **ADMIN-only**, including the history query boundary; employee financial screens
continue to show authorized location bills/receipts and the existing fine warning.
See [payment recovery](../docs/PAYMENTS.md) and [admin history](../docs/VEHICLE_HISTORY.md).

Version 0.7.0 adds fine issue and employee-requested/Admin-decided waiver screens
using `sp_issue_fine`, `sp_request_waiver` and `sp_decide_waiver`. No migration or new
runtime grants are required. Original charges remain immutable; decisions and
payments use the existing serialized fine ledger and audit trail. See [fine/waiver
workflow and uncertain outcomes](../docs/FINES.md).

MySQL does not provide application-user row filtering here. The shared desktop database login can read the tables, including hashes for login verification. Java must authenticate the human user, retain their actor ID in trusted session state, check read permissions, and use location-scoped prepared queries for staff screens. Never accept the actor ID or role from a form. The procedure actor parameter is **not** independent authentication: someone with direct runtime database credentials could impersonate another actor. Keep the DB local and credentials private; a later multi-client deployment should move JDBC and authentication into a trusted server API.

## JDBC write API

Use `CallableStatement`, typed parameters and registered OUT parameters. Each public CALL owns its transaction: use a dedicated connection with `autoCommit=true`, **no enclosing transaction**, and initialize every connection with `SET time_zone = '+00:00'` and strict SQL mode. Do not try to wrap several CALLs in a Java transaction: MySQL START TRANSACTION commits an existing transaction. Checkout and payment are intentionally separate durable actions; the unpaid bill remains recoverable if collection fails.

| Procedure | Inputs → output |
|---|---|
| `sp_check_in` | actor, location, plate, category, selected slot, entry UTC → session ID |
| `sp_check_out` | actor, session, exit UTC → bill ID |
| `sp_issue_fine` | actor, session, amount, reason → fine ID |
| `sp_request_waiver` | employee, fine, requested amount, reason → request ID |
| `sp_decide_waiver` | admin, request, approve boolean, approved amount (0 for rejection), reason |
| `sp_record_payment` | actor, bill or NULL, fine or NULL, amount, CASH/UPI/CARD, reference, retry key → receipt ID |

Entry/exit UTC timestamps are parameters for testability; normal Java screens supply the current trusted clock, not editable times. UTC DATETIME(6) values do not auto-convert timezones. Use `Instant` converted explicitly to/from UTC, or UTC `LocalDateTime`; use `BigDecimal` for every amount. Set Connector/J connection timezone to UTC and keep session timezone UTC. Normalize plates in Java exactly as the entry procedure does (uppercase, remove ASCII spaces/hyphens). A plate typo is a different vehicle; v1 has no plate correction workflow.

For payment retries, generate one UUID before the first attempt and retain it until the outcome is known. Identical retry returns the same receipt ID; changed details with the same key fail. Other mutations are not automatically idempotent: after a lost connection, query the relevant session/request/audit history before retrying. UPI/card references only record a manually confirmed payment; they do not contact or verify a provider. One tender covering a bill and fine uses two receipts and two keys in v1.

## Reporting and sample expectations

The views aggregate each ledger independently, preventing double-counting when a fine has multiple receipts and requests. Reporting queries use half-open `[start,end)` UTC boundaries. All seed locations use Asia/Kolkata, so the SQL demo converts local midnight with a fixed 330-minute offset. For other timezones, calculate the UTC boundaries with Java `ZoneId` to handle daylight saving. Never filter indexed timestamps with `DATE(timestamp)`.

Day-end separates visits, charges issued, receipts collected, waivers approved and current receivables. These are different events, so daily receipts need not equal daily charges. It includes visits still parked at the end of the day, even if they later checked out. There is no saved cash-close table in v1; export the queried report if required. Current balance views are not historical as-of balances. An as-of receivables report must restrict payment/decision timestamps to its cutoff too. Run a multi-query report in one read-only REPEATABLE READ transaction for a consistent snapshot, on a separate connection from write CALLs.

Seed uses synthetic plates, two locations, eight slots (one disabled), seven distinct vehicles, nine visits, eight bills, four fines, seven payments and four waiver requests (partial approval, full approval, rejection, pending). The same car has two locations in its history. The final bike visit remains open. Seed receipts, fines, decisions and audit timestamps are the actual import time; entry/exit and bill timestamps are historical demo times.

Expected whole-seed totals: parking billed **₹730**, parking paid **₹450**, parking due **₹280**; fines assessed **₹1,100**, waived **₹300**, fine payments **₹100**, fine due **₹700**. Total receipts **₹550**, total current receivables **₹980**. Audit rows **35**; the intentional payment retry adds no receipt or audit row.

Run `test_queries.sql` before editing demo data; it asserts these exact counts and checks rate-rounding boundaries, completed-session billing, nonnegative balances, global history and rejected operations. It creates/drops only two test procedures, so run it as the schema owner. If a rejection unexpectedly succeeds, stop and investigate on the disposable demo database; operational procedures commit their successful changes.

Delivery validation: static checks passed for balanced SQL parentheses, routine/grant coverage, transaction guards, seed financial totals, audit counts and six fee boundary cases. No MySQL server/client was available in the authoring workspace, so installation and database assertions have not been executed against MySQL. Run the scripts above before integrating JDBC.

Additional integration checks on a disposable copy: two simultaneous check-ins for the same slot/vehicle must yield one winner; simultaneous fine payment/waiver cannot make paid + waived exceed the fine; two same-key payment retries must yield one receipt; disabled slot and category mismatch must fail; checkout before entry must fail; an inactive user must fail. Change a future rate and verify new sessions use it while existing sessions retain the old rate. Use a fresh schema between destructive demo scenarios.

## Upgrade path

Keep location IDs on sessions and location/category rate versions. Later add a server API, provider-confirmed payment events, QR entry sources, reservations, audited adjustments/refunds and a report-close ledger through explicit migrations. Do not add network synchronization, recognition hardware, distributed identifiers or gateway state to the college version before they are needed.

Reference: MySQL's [generated-column rules](https://dev.mysql.com/doc/refman/8.4/en/create-table-generated-columns.html) and [CREATE TABLE constraints](https://dev.mysql.com/doc/refman/8.4/en/create-table.html) support the active-session uniqueness pattern used here.

## Slot management upgrade (0.8.0)

After migration 001, install [migration 002](migrations/002_slot_management.sql) as
the schema owner. Follow [SLOTS.md](../docs/SLOTS.md) for backup and exact steps.
The app requires schema 1.2.0. Admin-only routines add slots and save maintenance
settings with audit events. Existing rows are retained; never rerun seed data.

## Reports and expanded demo layout (0.9.0)

Reports read schema 1.2.0 with existing runtime SELECT grants; no new migration is
needed. See [report semantics and presentation setup](../docs/REPORTS.md). After
migrations 001/002, the schema owner can run `demo_capacity.sql` to reach at least
40 bike, 20 light-car and 10 heavy-vehicle slots per seeded location, retaining
all existing records. Newly owned slots provide occupied, overdue and maintenance
examples. Completed cases are tracked to make repeated setup safe. Do not rerun
the baseline seed. Demo actors have NULL password hashes and cannot sign in.

## Final sample labels (1.0.0)

`finalize_samples.sql` renames only tracked expanded sample vehicles to realistic
fictional registrations, preserving their identities and financial/history links.
Run once as owner with the app closed; it is repeat-safe and refuses collisions.
Fresh `demo_capacity.sql` uses the final labels already. Schema remains 1.2.0.
See [final release setup](../docs/FINAL_RELEASE.md) and the [core ERD](../docs/ERD.md).
