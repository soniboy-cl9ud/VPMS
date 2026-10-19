# Twelve-hour stay limit and recurring overstay fine

Confirmed on 20 October 2026: a visit may last **12 hours**. Beyond that, charge
**INR 50 for every started extra hour**, in addition to normal hourly parking.
The same default applies to all three vehicle categories and both demo locations.

| Elapsed stay | Overstay fine |
|---|---:|
| Exactly 12 hours | INR 0 |
| 12 hours + 1 minute | INR 50 |
| Exactly 13 hours | INR 50 |
| 13 hours + 1 minute | INR 100 |
| Exactly 24 hours | INR 600 |

The first extra interval starts immediately after the limit, including a one
microsecond overrun. Time is elapsed time from entry, not a calendar-day boundary.
Normal parking continues to use its captured hourly rate and started-hour rounding.

## Upgrade the existing database once

The Java feature requires schema **1.1.0**. Login reports that an update is required
until it is installed. Keep the application closed during the whole upgrade; MySQL
DDL commits separately and replacing procedures temporarily removes their grants.
Only the schema owner performs this installation, never `vpms_app`.

1. Close VPMS. In the VS Code terminal, save a private backup first:

   ```powershell
   $backupPath = Join-Path $env:TEMP ('vpms-before-overstay-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.sql')
   & 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysqldump.exe' -u root -p --single-transaction --routines --triggers --no-tablespaces "--result-file=$backupPath" vpms
   if ($LASTEXITCODE -ne 0) { throw 'Backup failed. Resolve it before upgrading.' }
   ```

   The dump contains private data and application password hashes. Keep it outside
   Git and do not share it or paste it into a conversation.

2. Open the MySQL client (use the MySQL administrator password at its masked prompt):

   ```powershell
   & 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' -u root -p
   ```

3. At `mysql>`, run:

   ```sql
   SOURCE C:/AKSHIT_PERSONAL/PROJECTS/VPMS/VPMS/database/migrations/001_overstay.sql;
   SELECT version FROM vpms.schema_version ORDER BY installed_at;
   ```

   Expect `Overstay policy installed: 12 hours, INR 50 per started extra hour` and
   version `1.1.0`, with no ERROR lines. The old `1.0.0` marker remains as history.
   The runtime role `vpms_runtime` must already exist (it does in the configured
   project). The script restores the check-in/out procedure grants it replaces.
   Do not rerun the original schema, seed or access-control creation scripts on
   your existing database. If this migration is interrupted, keep VPMS closed,
   resolve the reported error, then rerun this same migration. Each table ALTER is
   atomic and already-added column groups are skipped. Repeating a completed
   migration preserves visits, fines and location settings.

4. Type `exit;`, then run `mvn javafx:run` from the repository root. Existing
   application passwords and private database settings remain valid.

For a fresh installation, run the baseline schema, seed, seed assertions,
access-control and runtime health grant first, then this migration before using
the current Java application.

## What staff see

- Refresh the dashboard to update **OVERDUE** markers and the overdue count.
  These are snapshots on refresh, rather than background notifications.
- Select an occupied slot to see its entry time, captured limit, fine interval,
  accrued fine estimate and parking-plus-overstay estimate.
- Confirm checkout to save the final parking bill and, when needed, one automatic
  overstay fine. Both writes and their audit rows share the same transaction.
- Parking bills display parking and overstay balances separately, plus a combined
  total/due. Other manual fines are not included in these combined figures.

Fines accrue by duration; the database records one final fine at checkout covering
all extra intervals. There is no hourly scheduler and no incremental fine rows.
Repeated checkout cannot assess the same automatic fine again. A failed write
rolls back the bill, fine and departure together. Time limits never free a slot:
the slot remains occupied until staff confirms actual departure.

The fine uses the existing fine ledger, so existing payment and waiver procedures
can handle it without changing the parking bill. Payment collection and waiver
screens are still separate future milestones. Checkout does not record a payment.

## Policy snapshots and existing visits

Location policy is copied into each **new** session at entry. Later owner-approved
changes affect subsequent sessions. The defaults are 12 hours, 60-minute intervals
and INR 50 per interval, stored on `parking_location`. A runtime policy editor and
individual exemption/permit screens are not part of this milestone.

All visits already present when the migration runs retain NULL policy fields and
are exempt from this newly introduced overstay fine, including active visits.
Historical manual fines, payments, waivers and bills remain unchanged.

## Verification

Normal `mvn verify` covers calculation boundaries, money and service behavior.
For real MySQL transactions and JDBC mapping without changing the live database,
select JDK 21/Maven in the terminal, then run on Windows:

```powershell
.\database\tests\Run-OverstayTests.ps1
```

The runner creates a fresh data directory beneath ignored `target/`, starts a
separate MySQL process with networking disabled and a unique named pipe, loads the
baseline fixtures, applies the migration twice, runs SQL assertions and the Java,
JDBC and synthetic JavaFX checks, then shuts the server down. Test credentials are
random, local to that instance and removed from temporary configuration afterward.
The SQL fixture has an isolated-server guard and must never be sourced manually
into a live database. Do not run `mvn clean` while this test server is running.

Interactive acceptance after upgrade: check the connection, sign in, assign a new
vehicle, and confirm the checkout preview shows the new policy. Existing active
visits should instead show the legacy exemption. Automated isolated checks cover
overdue visits without changing timestamps on real parked vehicles or waiting
twelve hours.
