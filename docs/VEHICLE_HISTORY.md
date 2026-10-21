# Admin-only license-plate history

Version 0.6.0 adds **Vehicle history** to the Admin dashboard. Employee dashboards
do not include this tab. The service rejects employee sessions, and the repository
reloads the actor's active ADMIN role from MySQL. Each report query also checks that
database role; changing a role supplied by a client cannot grant access.

1. Sign in as an Admin and open **Vehicle history**.
2. Enter the full license plate and choose **Search vehicle** (or press Enter).
   Lowercase, spaces and hyphens normalize exactly as they do during check-in.
   The search is exact, not a substring or wildcard match.
3. Review every recorded visit across all locations, newest entry first. Each row
   shows location, slot, entry/exit and whether the vehicle is still parked/overdue.
   The summary identifies its current location/slot when there is an active visit.
4. Select a visit for its location/address, category, duration, entry/exit staff,
   captured hourly/overstay terms, parking bill and paid/due amounts, all fines and
   their paid/waived/due balances, receipts, and waiver requests/decisions with actors
   and timestamps. Active visits show estimates until checkout creates final charges.

The global parking-location selector does not limit this Admin report. Search does
not change records, check out a vehicle, or collect payment. A missing plate gives
a clear no-history message. Invalid plates are rejected before SQL; values use
prepared parameters. The read uses one separate read-only REPEATABLE READ transaction
so visits and their financial details come from a consistent snapshot. No password
fields are selected. Times display in IST for the current India-only locations.

Clear removes the current results. Clear/new searches and logout discard stale
background responses. Search again to reload after new visits or payments; the
report is a snapshot, not a live tracking service.

In the original demo data, `DL01AB1234` has visits at both CAMPUS and MARKET, with
billing, payment and fine/waiver history. Search it as an Admin to inspect the seeded
example; existing real data may add more visits.

The existing shared desktop runtime account remains a trusted local database client;
the app's roles do not secure direct access by someone possessing that account's
database credentials. A production multi-client installation needs a trusted server
boundary, as documented in [database design](../database/README.md).
