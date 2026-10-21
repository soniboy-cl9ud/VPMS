# Payments and saved receipts

Version 0.6.0 adds payment collection using the existing `sp_record_payment` procedure.
It needs schema 1.1.0 from the overstay milestone, with no further migration or
database reset. Database credentials and application passwords remain unchanged.

## Collect a payment

1. Restart VPMS with `mvn javafx:run`, sign in and select the originating parking location.
2. Open **Parking bills**, select a bill and choose **Collect payment**, or open the
   **Payments** tab directly.
3. Choose the parking bill or fine from **Charge to pay**. The list contains unpaid
   parking charges and all unpaid fines at this location, including manual fines.
4. Review original charge, paid, waived and outstanding amounts. Enter a positive
   payment with at most two decimal places, up to the remaining balance.
5. Select **Cash**, **UPI** or **Card**. UPI/Card require a reference for a payment
   already confirmed outside VPMS. Cash may optionally have a reference.
6. Choose **Record payment** once and wait. The app disables repeated submission
   and navigation during the write, then displays the saved numbered receipt.

Partial payments leave a balance due. Fully settled targets leave the charge
selector, while their receipts remain visible. Select a receipt to view its amount,
purpose, plate, location, method/reference, collector, timestamp and request ID.
Receipts persist in MySQL and can be reopened after logout or restart. Parking bills
reload their parking/overstay balance after payment. Other manual fines have their
own balances under Payments and in the admin history report.
Issue fines and request/decide reductions under **Fines & waivers**; see [FINES.md](FINES.md).

One receipt pays one parking bill **or** one fine. Paying both requires two explicit
payments; a failed second payment does not undo the first. A receipt records money
received externally; the app does not contact or verify a bank/payment provider.
Checkout and payment remain separate actions, and unpaid charges do not keep a
departed vehicle's slot occupied.

## Interrupted or uncertain payments

Before making a financial write, the app saves the actor, location, target, amount,
method, reference and generated UUID under ignored `config/pending-payments/`.
These are local recovery records, not passwords. Keep them private and outside Git.
File locks and atomic replacement prevent another instance from overwriting a
different unresolved payment for the same staff member.

If a connection drops, the app first looks for the receipt with that UUID. A match
confirms the existing payment rather than charging again. If it cannot establish
the outcome, it retains the request and locks its details. Select **Resolve / retry
same payment** to check/retry the identical request. The same UUID and payload are
safe even when the first payment already committed or fully paid the charge.

Recovery survives logout/restart on this same checkout: sign in as the original
collector, select the original location, open Payments and resolve the saved request.
An unresolved payment at another location blocks starting a replacement payment;
the screen identifies the original location ID. A definitive validation/procedure
rejection can safely clear the request. Confirmed receipt IDs remain confirmed if
receipt-detail loading or local recovery-file cleanup fails.

Do not delete unresolved recovery files, move to another checkout, or enter a new
payment for the same tender while its outcome is uncertain. If original location
access has been revoked or recovery storage is damaged/unwritable, have an admin
review the database receipt history and resolve access/storage before retrying.
There is no refund, receipt editing, or manual "forget an uncertain payment" action.

## Permissions and verification

Admins can collect at all locations; employees can read charges/receipts and collect
only at assigned locations. Every query and payment procedure rechecks active status
and current database permissions. Retry-key recovery is limited to the original
collector; normal location receipts remain available to authorized location staff.

Automated checks use a disposable MySQL instance, generated test-only credentials and
synthetic desktop records. Run the isolated suite as described in [OVERSTAY.md](OVERSTAY.md).
It covers partial/full tenders, all three methods, separate fine/parking balances,
overpayment rejection, simultaneous same-key/different-key calls, one receipt/audit
per logical payment, uncertain-outcome recovery and local journal persistence.

Interactive acceptance: record a payment actually received for a known unpaid test
bill, reopen the receipt after logout, then confirm the updated due amount. Do not
record fictitious payments against real balances merely to test the screen.
