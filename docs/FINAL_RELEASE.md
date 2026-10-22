# Final release — 1.0.0

The agreed college-project features are implemented. On 22 October 2026 the user
confirmed they work as intended. This release finishes presentation and usability:

- Smaller, consistent spacing, legible typography and clear primary actions.
- Compact sign-in card; setup and connection tools are expandable.
- A single dashboard header/location row and selected-tab sizing, without blank
  space inherited from longer report pages.
- Slot-code search, category/status filters and readable availability badges.
  Counts describe the whole location; filters affect only the displayed rows.
  Changing a filter clears the selection to prevent assignment to a hidden slot.
- Shorter help text, tables sized to their records, and expandable fine details.
- Realistic fictional sample registrations and readable synthetic staff names.
- Core ERD and final setup/verification documentation included in the repository.

Financial rules, permissions, slot capacities and existing records are preserved.
The build is version **1.0.0**; the database remains **1.2.0**.

## Checkout and scrolling correction — 23 October 2026

The `v1.0.0` tag now includes a correction for checkout details being clipped after
background loading. Selected tabs recalculate their height when their content
changes; dashboard pages keep their natural height and scroll when needed.
Normal and overdue checkout confirmations remain reachable at small window sizes.

Close any running VPMS window and restart from the existing project root:

```powershell
mvn clean javafx:run
```

This correction requires no database migration, reset or sample-data reload. Private
settings and existing vehicles, visits, bills and receipts remain as configured.
The Git history retains the original release commit; `v1.0.0` points to the corrected
commit at the user's explicit request. Other existing clones can obtain the source
with `git pull --ff-only`; refreshing their old local tag additionally requires
`git fetch origin tag v1.0.0 --force`.

## Existing 0.9.0 installation: finish sample labels once

The UI update works immediately after restart. Existing database rows need this
separate owner-run step because the normal runtime account cannot update vehicle
records directly. Close VPMS and keep it closed until setup completes.

Back up privately outside Git, then open the MySQL owner prompt from PowerShell:

```powershell
$backupPath = Join-Path $env:TEMP ('vpms-before-final-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.sql')
& 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysqldump.exe' -u root -p --single-transaction --routines --triggers --no-tablespaces "--result-file=$backupPath" vpms
if ($LASTEXITCODE -ne 0) { throw 'Backup failed. Resolve it before continuing.' }
& 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' -u root -p
```

Enter the owner password only at the masked prompts. At **`mysql>`**, run:

```sql
SOURCE C:/AKSHIT_PERSONAL/PROJECTS/VPMS/VPMS/database/finalize_samples.sql;
```

Expect **Final sample labels ready** and a renamed count, without ERROR lines.
A previously expanded layout has up to 43 vehicle identities to rename (the shared
history vehicle has two visits). Repetition reports zero newly renamed vehicles.
If a proposed registration belongs to another vehicle, the entire rename is
rejected. No vehicles are merged. Resolve the conflict privately before rerunning.
If no expanded dataset exists, the script reports that nothing was changed.

The script updates only known old registrations linked to tracked sample cases.
It preserves vehicle IDs, sessions, slots, bills, fines, receipts and waiver links.
Each rename adds an audit row. Historical audit entries keep their original labels
so that past recorded events are not rewritten. Existing application usernames,
passwords, roles and custom registrations stay as configured. Original synthetic
setup-actor display names become Karan Mehta, Arjun Singh and Meera Kapoor; those
setup accounts still have no configured login password.

Type `exit;`, return to the existing project root and run:

```powershell
mvn javafx:run
```

Do not rerun `schema.sql` or `seed_data.sql` against the working database.

## Sample registrations

All values below are fictional examples, not verified real vehicle registrations.

| Example | Registration(s) |
|---|---|
| CAMPUS bikes | DL08SA4101–DL08SA4112 |
| MARKET bikes | DL09SB4201–DL09SB4212 |
| CAMPUS light cars | DL01CA5101–DL01CA5106 |
| MARKET light cars | DL02CB5201–DL02CB5206 |
| CAMPUS heavy vehicles | HR38HA6101–HR38HA6102 |
| MARKET heavy vehicles | HR55HB6201–HR55HB6202 |
| Shared completed history | DL03CT7301 |
| Partly paid bike visits | UP16BA7401, HR26BB7402 |

Search **DL03CT7301** as Admin to show its two completed visits. For an existing
installation, rename first so this search matches the new labels. Fresh expanded
setup through `demo_capacity.sql` already uses these labels; see [REPORTS.md](REPORTS.md).
The ordinary original seed registrations already use realistic formats and remain.

## Final presentation check

1. Sign in with an existing application account; inspect both large and small windows.
2. Filter slots by category/status, search a code and assign an available slot.
3. Review checkout/bill/payment, fines/waivers and Admin-only history/reports.
4. Search the shared sample plate after owner setup; reopen a saved receipt.
5. Export a report to a private location. Log out and check Employee scope.

Prior feature acceptance was supplied by the user. Automated checks and visual
inspection of the final UI are recorded in [VERIFICATION.md](VERIFICATION.md).
The user's owner-run label change and final manual presentation restart are separate
from disposable automated database checks; successful live execution is not assumed.
