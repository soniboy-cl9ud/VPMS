# Manual fines and employee-requested waivers

Version 0.7.0 adds **Fines & waivers** to Admin and Employee dashboards. It uses
the existing schema 1.1.0 procedures and runtime grants. Restart the app; no database
migration, password change or reseeding is needed.

## Issue a fine

1. Sign in and select the originating location. Employees use assigned locations;
   Admins can use any location, including an inactive one with historical visits.
2. Open **Fines & waivers → Fines**. The list includes manual and automatic
   overstay fines with their original, paid, waived and outstanding amounts.
3. In **Issue a manual fine**, select the exact parking visit. Check its plate,
   slot, entry/exit and visit ID; the same plate can have multiple visits.
4. Enter a positive amount with at most two decimal places and a reason of
   1–255 characters, then choose **Issue fine** once and wait for the saved fine ID.

Both Admins and authorized Employees may issue fines. The visit can be active or
already checked out. This adds a separate fine ledger entry and audit row; it does
not change the parking bill or check a vehicle out. Multiple separate infractions
can legitimately have separate fines on one visit. Scroll within the window to
reach the forms and review details on smaller screens.

## Employee requests a reduction

1. Sign in as an **Employee**, select the fine's location, and open the Fines tab.
2. Select a fine with an unpaid balance. In **Request a fine reduction**, enter
   the amount to reduce and the supporting reason, then choose **Request waiver**.
3. Review the saved request under **Waiver requests**. It stays **PENDING** until
   an Admin decides it. Refresh to load current status.

The request can cover a manual or automatic overstay fine. It cannot exceed the
current unpaid fine. Only one pending request per fine is allowed, across all
employees. Requests do not reserve money: payment can reduce the amount available
for approval while the request is pending. Further requests are possible after a
decision if an unpaid balance remains.

## Admin decides the request

1. Sign in as an **Admin**, select the same location and open
   **Fines & waivers → Waiver requests**.
2. Select a pending request and review the requester, reason, requested amount
   and current unpaid fine.
3. Enter an approved reduction and decision reason, then choose **Approve amount**.
   Use the full requested amount or a smaller amount for partial approval. Approval
   cannot exceed either the request or current unpaid fine.
4. To decline, enter a decision reason and choose **Reject request**. This always
   approves zero; the approval-amount field is not used for rejection.

Employees cannot approve requests. Admin accounts do not submit employee requests.
An Admin cannot decide their own request, including one they submitted before
being promoted. Role, active status and location permissions are rechecked against
MySQL, and the stored procedure serializes decisions and payments on the fine row.
Already-decided requests remain visible with decision actor, time, reason and amount.
Identical repeated decisions can recover the saved result; they never apply a
second reduction. Original fine amounts and payment receipts remain unchanged.

Example: fine INR 500 → employee requests INR 300 → Admin approves INR 200 →
original fine remains INR 500, waived becomes INR 200, due becomes INR 300. Record
the remaining INR 300 under **Payments**. The fine then shows paid INR 300, waived
INR 200 and due INR 0. An Admin's plate history also includes the fine and decisions
after searching again.

## Uncertain write outcomes

Navigation and repeat submission are disabled while saving. Definite lock rollbacks
have bounded retries; network errors are never automatically replayed.

The original fine/waiver procedures do not accept payment-style request UUIDs.
After a lost response, Java checks the scoped saved records: a single matching new
manual fine, a matching pending request, or the identical saved decision can recover
its ID. Confirmed IDs stay successful even if the screen's subsequent refresh fails.

If a manual fine's outcome remains uncertain, the screen blocks issuing another
fine and shows the affected location, visit, plate, amount and reason. Refresh and
review the saved records. **Review complete — start a new fine** is an explicit
acknowledgement for starting a separate operation, not an automatic retry. The
screen's review hold is not a durable server request key; after closing/restarting
the app following an interrupted fine issue, review the original location's fines
before entering it again. Waiver request/decision uncertainty should likewise be
resolved by reviewing request status and identity before a fresh submission.

This differs from [payments](PAYMENTS.md), which retain a durable UUID and local
recovery record for an identical payment retry. Do not assume that a network failure
means a fine or decision failed to save.

## Verification

The isolated database suite covers manual issue, partial/full approval, rejection,
original-charge preservation, payment after approval, current-balance validation,
same-result recovery, active/role/location rules, promoted-requester self-approval
rejection, competing requests and simultaneous payment/approval. Desktop checks
use synthetic records and cover the complete multi-account workflow and uncertainty
review hold. No successful automated fine or waiver is written to the user's live
database. Run `database/tests/Run-OverstayTests.ps1` to exercise the disposable suite.

Interactive acceptance: use a known test visit and separate Employee/Admin accounts
to issue a justified test fine, request a reduction, approve/reject it and settle
the remaining amount. Verify the record survives logout and appears in Admin history.
