# Checkout and saved parking bills

The current version also applies the [12-hour overstay policy](OVERSTAY.md).
Install that database migration before running the upgraded application. Bills now
show parking charges and the separate automatic overstay fine, with combined due.

## Workflow

1. Close the old window and start the current application with `mvn javafx:run`.
2. Sign in and select the vehicle's parking location.
3. In **Parking slots**, select an OCCUPIED slot. The right-hand panel selects Checkout.
4. Review the vehicle registration, entry time, entry-time hourly rate and estimated charge.
5. Select **Confirm checkout**. Wait for completion; navigation/repeat submission is disabled while it runs.
6. The **Parking bills** tab opens with the saved bill selected. It shows the final
   charge, paid amount, amount due, entry/exit times, billed hours and captured rate.
7. Return to Parking slots. The departed vehicle no longer occupies the slot.

A normally enabled slot becomes AVAILABLE. A disabled slot or inactive location
remains DISABLED after its occupant leaves. Existing vehicles can leave inactive
locations if the acting user still has the required location permission.

## Billing rules

MySQL's `sp_check_out` is authoritative and creates exactly one bill for the visit.
The preview is an estimate at its displayed snapshot; time continues until confirmation.
Final exit time comes from the database's UTC clock. Screen and bill times are shown
in IST for the project's current India-only locations.

- Minimum charge is one hour, including an immediate checkout.
- Started hours round up: 60 minutes is one hour; 60 minutes plus one microsecond is two.
- Amount = billed hours × hourly rate captured when the vehicle entered.
- Changing a current parking rate never reprices an existing visit.
- All amounts use decimal INR values; there is no tax, grace period or daily cap in v1.

Example at a captured INR 40/hour: 10 minutes costs INR 40, exactly 60 minutes costs
INR 40, and 61 minutes costs INR 80.

## Bills and payment are separate

Checkout saves the exit, parking bill and audit action together, and frees the slot
even if the parking bill or a fine is unpaid. It does not insert a payment or mark
a new bill paid. The bill list reads actual receipts from `v_bill_balance`; existing
seed bills can already be fully or partially paid. Parking charges and fines are
separate ledgers. Payment collection is the next milestone.

Open Parking bills again after logout/restart, or use Refresh bills to reload the
current location's saved charges and balances. Employees can see their assigned
locations only; admins can view all locations. The receipt text can be selected and
copied. PDF/printing is not part of this milestone.

## Concurrent changes and recovery

The confirmation contains the session identity returned by the preview, with no
editable actor, exit-time or price fields. The service rechecks location permission
and active visit before CALL. If another vehicle now occupies that slot, a stale
confirmation cannot check out the replacement vehicle.

If the requested visit was already checked out, the service recovers its existing
bill instead of creating another bill. This also handles a dropped COMMIT response
when the saved bill can be read. Only definite deadlock/lock-timeout rollbacks are
retried automatically (up to three calls on fresh connections). Unresolved network
errors remain ambiguous: refresh bills and slot state before retrying.

A returned bill ID confirms checkout even if its subsequent detail read fails.
The UI retains that confirmation and lets the user refresh the bill list. Each CALL
uses auto-commit true; the stored procedure owns its transaction. No outer Java
transaction wraps checkout or combines it with payment.

## Verification

Unit tests cover billing boundaries, decimal charges, stale visits, rejected access,
existing-bill recovery, lost responses, post-commit read failures, resource closure,
UTC parameters and bounded retries. The desktop test simulates confirmation, bill
generation, the freed slot and reopening the saved bill after logout.

Live MySQL tests read known seeded bills, verify location restrictions, recover an
already closed visit and make an unauthorized checkout CALL that must be rejected.
Bill/audit counts are checked before and after that rejected CALL. No live active
vehicle is checked out automatically by the test suite.

The first successful live checkout remains your interactive acceptance step. Choose
an actual development visit you intend to close, inspect the resulting bill and
verify slot availability after restart. Do not delete history or reinstall the
schema/seed scripts to free a slot.
