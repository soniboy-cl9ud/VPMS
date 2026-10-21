# Admin slot management — version 0.8.0

The four seeded slots per location are sample capacity. Admins can add more slots
at any existing location through **Slot management**. There is no four-slot limit.

## Upgrade the existing database

Close VPMS before upgrading. Schema 1.1.0 must already be installed. As the schema
owner, save a private backup outside the repository first:

```powershell
$backupPath = Join-Path $env:TEMP ('vpms-before-slots-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.sql')
& 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysqldump.exe' -u root -p --single-transaction --routines --triggers --no-tablespaces "--result-file=$backupPath" vpms
if ($LASTEXITCODE -ne 0) { throw 'Backup failed. Resolve it before upgrading.' }
& 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' -u root -p
```

Enter the MySQL administrator password privately at the masked prompts. At
`mysql>`, run:

```sql
SOURCE C:/AKSHIT_PERSONAL/PROJECTS/VPMS/VPMS/database/migrations/002_slot_management.sql;
SELECT version FROM vpms.schema_version ORDER BY installed_at;
```

Expect `installed: slot management 1.2.0`, a `1.2.0` version row, and no ERROR lines.
If any error occurs, keep the app closed, resolve it and rerun this migration.
Do not rerun the original schema or seed scripts. The migration adds two checked,
audited procedures and their runtime EXECUTE grants; existing business records,
passwords and connection settings are preserved. Repeating this migration is safe.
MySQL DDL commits separately, so the application must remain closed until it ends.
The `vpms_runtime` role must already exist, as it does in the configured project.

Type `exit;`, then run `mvn javafx:run` from the existing repository root. The
application now checks for schema 1.2.0 before login. For a fresh installation,
install the baseline schema, seed, assertions, access-control and health grant,
then migrations **001** and **002**, in that order.

## Use the screen

1. Sign in as an Admin and select a parking location.
2. Open **Slot management**. Enter a slot code such as `C-05`, choose its vehicle
   category, then select **Add slot**. New slots start enabled.
3. Select an existing slot, then choose **Disable selected slot** for maintenance
   or **Enable selected slot** to accept new entries again.
4. Return to **Parking slots** to assign vehicles. Availability and counts reload
   after a successful change. Other open application windows should use Refresh.

Codes accept 1–20 ASCII letters, numbers, hyphens or underscores and must start
with a letter or number. Leading/trailing spaces are removed and letters become
uppercase. Codes are unique within a location; the same code can exist elsewhere.
Adding an existing code with the same category returns the existing slot without
creating another slot or audit event. A different category is rejected. It never
silently changes an existing slot's category or maintenance setting.

A disabled occupied slot still displays **OCCUPIED** and its current plate, while
**Enabled** shows **No**. Its visit, charges and checkout remain valid. After
checkout it displays **DISABLED** until an Admin enables it. No slot, visit or bill
is deleted. An inactive location still blocks new entry even if a slot is enabled.
New slots use the location's existing category rates and overstay policy.

## Access, audit and interrupted saves

Employees cannot see the management tab. Services, reads and stored procedures
check the active Admin role from MySQL. Runtime credentials have no direct table
UPDATE/INSERT permission. As with the rest of this college desktop project,
database credentials belong only on trusted local machines.

Creation writes an `ADD_SLOT` audit event. A maintenance change writes
`SET_SLOT_ENABLED` with its old and new values. Repeating an unchanged setting
writes no extra event. Concurrent duplicate additions create only one slot.
Check-in and maintenance changes lock the same slot row: a disabled slot cannot
accept a new entry, and an already accepted entry remains a valid active visit.

If a save response is lost, Refresh and inspect the slot before retrying. Adding
the same code/category safely reuses it. Maintenance buttons save an explicit
enabled/disabled state; a later Admin's choice can supersede an earlier choice.
