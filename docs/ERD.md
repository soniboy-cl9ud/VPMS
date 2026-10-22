# Core application ERD

[Open the PDF diagram and relationship appendix](diagrams/VPMS-Clean-Core-ERD.pdf)
or [zoom into the SVG](diagrams/VPMS-Clean-Core-ERD.svg).
The [editable Graphviz source](diagrams/VPMS-Clean-Core-ERD.dot) and
[relationship register](diagrams/VPMS-Core-Relationships.csv) are included.

The core view contains 12 business tables: `app_user`, `user_location`,
`parking_location`, `vehicle_category`, `vehicle`, `parking_slot`, `parking_rate`,
`parking_session`, `parking_bill`, `fine`, `waiver_request` and `payment`.
It shows primary/foreign keys, uniqueness, optional values, cardinalities and
identifying versus non-identifying relationships. Grouped staff-role connectors
are expanded in the PDF appendix. It is a simplified business view, not a promise
that the deployed database has only 12 tables or that all columns are shown.

`user_location` resolves the user/location many-to-many assignment without a
multivalued column. Other repeated visits, receipts and requests are separate rows.
Surrogate-key tables have their own identity even where their lifecycle depends
on a parent; dependency alone does not make a table a weak entity. The associative
composite-key assignment is identified by both parents. Payment targets are XOR:
a receipt belongs to exactly one bill or one fine, never both.

Audit, schema version, captured overstay-policy support and additive sample-setup
tracking remain in the implemented database. Reporting views are derived results,
not extra copies of business entities. Captured rates and policies preserve historical
terms and must not be removed merely because a current rate also exists.
See [database design](../database/README.md) and migrations for the complete physical
schema. The final UI update makes no table deletions or structural schema changes.
