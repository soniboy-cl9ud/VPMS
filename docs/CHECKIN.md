# Slot-first vehicle assignment

The application now follows this sequence:

1. Sign in and choose a permitted parking location.
2. Select an **AVAILABLE** slot in the table.
3. Enter the vehicle registration in the form beside the table.
4. Select **Assign slot**.
5. Wait for the saved session number and refreshed OCCUPIED status/counts.

The selected slot supplies the category; no second category dropdown is needed.
Java creates the corresponding TwoWheeler, LightFourWheeler or HeavyFourWheeler to
validate/normalize the registration. Existing vehicles retain their recorded
category; a mismatch is rejected and requires choosing an appropriate slot.

This operation writes to MySQL. It creates/reuses the vehicle, creates an active
parking session, captures the applicable location/category hourly rate and records
the acting user in the audit log. The assignment survives Refresh, logout and
application restart. Occupancy is derived from sessions; Java never directly
flips an availability flag.

Any outstanding fines across locations are shown on the entry receipt so staff
can inform the driver. They do not automatically block entry.

## Capacity

Four slots at each of the two locations are **seed sample data**. There is no
four-slot limit in Java or the database. The dashboard lists rows from MySQL and
counts whatever slots are configured. A future administrator screen can expose
slot creation/disablement; in the current design, that configuration is owner-only.

For example, a schema owner can add another light four-wheeler slot with the
following statement, after checking that `C-03` is not already in use at CAMPUS:

```sql
INSERT INTO vpms.parking_slot(location_id, category_id, slot_code)
SELECT l.location_id, c.category_id, 'C-03'
FROM vpms.parking_location l CROSS JOIN vpms.vehicle_category c
WHERE l.code = 'CAMPUS' AND c.code = 'LIGHT_FOUR_WHEELER';
```

This is an optional example, not a migration or an automatically executed script.
The existing category rate applies. New location/category combinations also need
an applicable parking_rate. Employees need user_location assignments for a new
location. Refresh the application after configuration. Do not rerun the seed scripts
to increase capacity.

## Rejections and recovery

- Occupied/disabled slots cannot enable the assignment form.
- Invalid registrations cannot create a session.
- Location/user permission and live slot state are checked again before the write.
- The stored procedure locks and checks the slot/vehicle, preventing two active
  sessions for a vehicle or simultaneous occupants of a slot.
- A stale slot selection triggers an explanatory rejection and refresh.
- Navigation and repeat submission are disabled while assignment is pending.
- Entry time comes from MySQL's UTC clock rather than the desktop clock.
- Only deadlock/lock-timeout rollbacks are automatically retried, at most three
  calls. A network failure is ambiguous: refresh and inspect the slot before retrying.

All writes use `CallableStatement` and `sp_check_in` with auto-commit true. The
procedure owns its transaction. Connector/J is configured with
`noAccessToProcedureBodies=true` so the restricted runtime role can call procedures
without receiving permission to inspect their source. This is a driver setting,
not a new database grant. See the [Connector/J metadata documentation](https://dev.mysql.com/doc/connectors/en/connector-j-connp-props-metadata.html).

## Verification and next work

Automated assignment/UI tests use synthetic data. Live MySQL checks read the
existing data and attempt an unassigned-location entry that must be rejected before
any data is written; history counts are checked before and after. They do not
automatically park a test vehicle in the user's database.

To verify the successful live path, choose an available slot and a registration you
intend to use in this development database. The resulting visit remains active.
Use the [checkout screen](CHECKOUT.md) to end the visit and generate its parking bill.
Payment collection is the next milestone. Do not manually delete the session or
rerun schema/seed scripts to free the slot.

The opt-in JDBC tests rely on the seeded accounts and historical bills, and tolerate
additional entries and changing occupancy. The separate SQL `test_queries.sql`
script still expects exact initial seed counts; run that fixture-specific script
before modifying demo data or in a separate test database. Ordinary `mvn verify`
unit tests do not require the database and do not change parking data.
