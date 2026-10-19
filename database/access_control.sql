-- OPTIONAL: run as DBA after schema.sql, before connecting the Java app.
-- Creates a role only: no passwords or login accounts are shipped here.
-- Create a localhost-only account separately, with a strong private password,
-- then GRANT 'vpms_runtime' TO that account and SET DEFAULT ROLE for it.
-- The schema/routine owner and runtime account MUST be different accounts.
CREATE ROLE 'vpms_runtime';
GRANT SELECT ON vpms.parking_location TO 'vpms_runtime';
GRANT SELECT ON vpms.app_user TO 'vpms_runtime';
GRANT SELECT ON vpms.user_location TO 'vpms_runtime';
GRANT SELECT ON vpms.vehicle_category TO 'vpms_runtime';
GRANT SELECT ON vpms.vehicle TO 'vpms_runtime';
GRANT SELECT ON vpms.parking_slot TO 'vpms_runtime';
GRANT SELECT ON vpms.parking_rate TO 'vpms_runtime';
GRANT SELECT ON vpms.parking_session TO 'vpms_runtime';
GRANT SELECT ON vpms.parking_bill TO 'vpms_runtime';
GRANT SELECT ON vpms.fine TO 'vpms_runtime';
GRANT SELECT ON vpms.waiver_request TO 'vpms_runtime';
GRANT SELECT ON vpms.payment TO 'vpms_runtime';
GRANT SELECT ON vpms.audit_log TO 'vpms_runtime';
GRANT SELECT ON vpms.v_bill_balance TO 'vpms_runtime';
GRANT SELECT ON vpms.v_fine_balance TO 'vpms_runtime';
GRANT SELECT ON vpms.v_payment_receipt TO 'vpms_runtime';
GRANT SELECT ON vpms.v_slot_availability TO 'vpms_runtime';
GRANT EXECUTE ON PROCEDURE vpms.sp_check_in TO 'vpms_runtime';
GRANT EXECUTE ON PROCEDURE vpms.sp_check_out TO 'vpms_runtime';
GRANT EXECUTE ON PROCEDURE vpms.sp_issue_fine TO 'vpms_runtime';
GRANT EXECUTE ON PROCEDURE vpms.sp_request_waiver TO 'vpms_runtime';
GRANT EXECUTE ON PROCEDURE vpms.sp_decide_waiver TO 'vpms_runtime';
GRANT EXECUTE ON PROCEDURE vpms.sp_record_payment TO 'vpms_runtime';
-- No direct INSERT/UPDATE/DELETE, no helper EXECUTE, no routine creation.
-- Login account setup, slot/rate configuration, and schema migrations are
-- owner-only setup operations in v1, not Java app features.
