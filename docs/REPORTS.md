# Admin reports and presentation dataset — version 0.9.0

This completes the agreed college-project feature scope. The final 1.0.0 polish and sample-label upgrade are described in [FINAL_RELEASE.md](FINAL_RELEASE.md).
The application still uses schema **1.2.0**; reports need no new migration.

## Open reports

Sign in as Admin, select a location and open **Reports**. Choose an inclusive
start/end date and select **Generate report**. Select **All parking locations** to
combine sites. The default range is the last 30 calendar days. Ranges are limited
to 366 days and cannot end after today. All dates use Asia/Kolkata (IST).

- **Daily activity:** entries, exits, occupied slots at the end of each day,
  parking bills issued, fines issued, receipts and approved waiver amounts.
- **Collections:** amounts and receipt counts by location, payment purpose and
  Cash/UPI/Card method, within the selected date range.
- **Current position:** capacity, available/occupied/disabled-empty slots, overdue
  vehicles, unpaid parking bills, unpaid fines and pending waiver requests at the
  report snapshot. These current values include all history and do not use the
  selected date range.

The summary adds entries, exits and financial events across the selected days.
Daily occupancy is a sequence of snapshots and is deliberately not added together.
For today the occupancy cutoff is the report generation time; completed past days
use the instant immediately before the next midnight. A visit exiting exactly at
midnight belongs in the following day's exits and remains in the previous day's
closing occupancy. SQL uses UTC half-open ranges derived from IST calendar dates.

Each money movement uses its own event date: bills/fines when issued, receipts when
collected and approved waivers when decided. A payment for an old bill can therefore
appear in today's collections. Charge totals and collected totals need not match.
Current debt excludes active visits without bills and estimated overstay amounts.
Pending/rejected waiver requests never reduce debt. Cash/UPI/Card here remain manual
records of external collection, with no payment-provider integration.

Use **Export CSV** to choose a destination and save exactly the loaded snapshot.
The UTF-8 report contains separate labelled activity, collections and current-position
sections, with dates, location scope and snapshot time. Spreadsheet formula-like text
is escaped. Export becomes unavailable when filters change until a fresh report loads.
Keep exported financial data private; `exports/` is ignored by Git if used locally.

Reports are Admin-only in the UI and service, with the active database role checked
inside a read-only repeatable-read transaction. Aggregating each ledger separately
prevents multiple payments or waiver rows from multiplying totals. Reports perform
no writes and never change a vehicle's slot or balances.

## Install the larger demo dataset once

The expansion is additive presentation data for the existing local college/demo
database. Close VPMS first. Do not rerun the original schema or seed scripts.
If schema 1.2.0 is not installed yet, complete [SLOTS.md](SLOTS.md) first.

Back up privately outside the repository, then open MySQL as the schema owner:

```powershell
$backupPath = Join-Path $env:TEMP ('vpms-before-demo-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.sql')
& 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysqldump.exe' -u root -p --single-transaction --routines --triggers --no-tablespaces "--result-file=$backupPath" vpms
if ($LASTEXITCODE -ne 0) { throw 'Backup failed. Resolve it before continuing.' }
& 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' -u root -p
```

Enter the MySQL administrator password at the masked prompts. At `mysql>`, run:

```sql
SOURCE C:/AKSHIT_PERSONAL/PROJECTS/VPMS/VPMS/database/demo_capacity.sql;
```

Expect `Demo capacity ready` followed by category/availability counts and no ERROR
lines. Type `exit;`, then launch `mvn javafx:run` from the existing repository root.

Both CAMPUS and MARKET target this capacity:

| Category | Slots per location |
|---|---:|
| Two wheeler | 40 |
| Light four wheeler | 20 |
| Heavy four wheeler | 10 |
| Total | 70 |

Existing custom/used slots are retained and count toward these targets. If a layout
already has many custom slots, a few additional slots can be needed to create demo
examples without taking over any existing slot. Nothing is removed to enforce 70.
Admins can add further capacity later; the figures are the presentation layout.

New examples per site:

- 20 occupied demo vehicles: 12 bikes, six light cars and two heavy vehicles.
- Five empty disabled slots: two bikes, two light cars and one heavy vehicle.
- Two overdue vehicles within those 20 occupied examples, ready for overstay checkout.
- A fully paid historic car visit and a partly paid bike visit.
- A INR 500 fine with INR 200 approved relief, INR 100 paid and INR 200 still due,
  plus a separate INR 100 fine with a pending INR 50 waiver request.

The original sample records remain, so occupancy/disabled totals may be higher.
The partly paid visits occur a few hours before setup; the shared history plate
visits CAMPUS three days before setup and MARKET two days before setup. Receipts,
manual fines and waiver decisions use the actual setup time. Select the last seven
days for a compact presentation; report totals also include any of your own activity.

Fresh setup uses realistic fictional registrations. Search **DL03CT7301** as Admin
to show the two completed visits across locations. Existing 0.9.0 samples first need
the [final label upgrade](FINAL_RELEASE.md). The occupied light car at each site has
the fine/waiver examples. Synthetic setup actors are Karan Mehta, Arjun Singh and
Meera Kapoor; their password hashes are NULL, so they cannot sign in. Your existing Admin/Employee
passwords are preserved. Continue using your own accounts to demonstrate the app.

Only newly created, script-marked slots with no existing visit history can become
demo examples. `vpms_demo_slot` and `vpms_demo_case` retain progress; operational
writes still use the checked, audited parking/fine/payment procedures. The script
does not wrap those transaction-owning procedures in an outer transaction. If it
is interrupted, keep VPMS closed, resolve the error and rerun the same file.
Completed cases are skipped. Repeating setup does not duplicate visits/payments
or re-occupy a demo vehicle after you have checked it out. User changes to completed
maintenance examples are also retained. Reserved demo-account name conflicts stop
setup rather than overwriting passwords or roles.

## Feature-complete presentation checklist

1. Sign in as Employee: select an available slot, enter a plate, assign it; verify
   disabled slots reject entry and other locations are inaccessible.
2. Check out a demo overdue vehicle: review normal parking and the separate INR 50
   per started extra hour after 12 hours; collect parking/fine amounts under Payments.
3. Issue a manual fine, request a waiver as Employee, then approve partially or reject
   as a different Admin. Collect the remaining amount and review the saved receipt.
4. Search DL03CT7301 as Admin. Confirm Employees have no global history search.
5. Add a slot and disable/re-enable it as Admin, preserving occupied visits.
6. Generate one-site/all-site reports, compare collections with receipt rows and
   current balances with Payments, then export CSV.
7. Log out and sign in as Employee to show that Reports, global history and slot
   management are unavailable. Restart to show data persists.

Read [verification](VERIFICATION.md) for observed test results. This feature milestone
does not claim that the user's database setup or final presentation acceptance has
already been performed.
