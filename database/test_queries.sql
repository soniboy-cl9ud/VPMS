-- Run after seed_data.sql. Assertions are read-only except temporary test routines.
USE vpms;
SET time_zone = '+00:00';
DELIMITER $$
CREATE PROCEDURE sp_test_seed()
BEGIN
  IF (SELECT COUNT(*) FROM parking_session)<>9
     OR (SELECT COUNT(*) FROM parking_bill)<>8
     OR (SELECT COUNT(*) FROM payment)<>7
     OR (SELECT COUNT(*) FROM waiver_request WHERE status='PENDING')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: seed counts / payment retry';
  END IF;
  IF (SELECT SUM(amount) FROM parking_bill)<>730.00
     OR (SELECT SUM(amount) FROM payment WHERE bill_id IS NOT NULL)<>450.00
     OR (SELECT SUM(outstanding_amount) FROM v_bill_balance)<>280.00
     OR (SELECT SUM(amount) FROM fine)<>1100.00
     OR (SELECT SUM(waived_amount) FROM v_fine_balance)<>300.00
     OR (SELECT SUM(paid_amount) FROM v_fine_balance)<>100.00
     OR (SELECT SUM(outstanding_amount) FROM v_fine_balance)<>700.00 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: financial totals';
  END IF;
  IF (SELECT COUNT(DISTINCT s.location_id) FROM parking_session s JOIN vehicle v
      ON v.vehicle_id=s.vehicle_id WHERE v.registration_number='DL01AB1234')<>2 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: cross-location history';
  END IF;
  IF EXISTS(SELECT 1 FROM v_bill_balance WHERE outstanding_amount<0)
     OR EXISTS(SELECT 1 FROM v_fine_balance WHERE outstanding_amount<0)
     OR EXISTS(SELECT 1 FROM parking_session s LEFT JOIN parking_bill b USING(session_id)
       WHERE (s.exit_at IS NOT NULL AND b.bill_id IS NULL)
          OR (s.exit_at IS NULL AND b.bill_id IS NOT NULL))
     OR EXISTS(SELECT 1 FROM parking_bill b JOIN parking_session s USING(session_id)
       WHERE b.billed_hours<>GREATEST(1,(TIMESTAMPDIFF(MICROSECOND,s.entry_at,s.exit_at)+3599999999) DIV 3600000000)
          OR b.amount<>b.billed_hours*s.hourly_rate) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: bill/session/balance integrity';
  END IF;
  IF (SELECT COUNT(*) FROM audit_log)<>35 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: operational audit count';
  END IF;
  SELECT 'PASS: seed counts, fee boundaries, balances, history, retry, audit' AS result;
END$$
CALL sp_test_seed()$$
DROP PROCEDURE sp_test_seed$$

-- These must fail BEFORE changing data. Unexpected success signals test failure.
CREATE PROCEDURE sp_test_rejections()
BEGIN
  DECLARE v_failed BOOLEAN;
  DECLARE v_out BIGINT UNSIGNED;
  SET v_failed=FALSE;
  BEGIN
    DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_failed=TRUE;
    CALL sp_check_in(2,2,'TEST9001',2,6,'2026-10-15 14:00:00',v_out);
  END;
  IF NOT v_failed THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: cross-site employee access'; END IF;
  SET v_failed=FALSE;
  BEGIN
    DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_failed=TRUE;
    CALL sp_check_in(2,1,'TEST9002',1,1,'2026-10-15 14:00:00',v_out);
  END;
  IF NOT v_failed THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: occupied slot accepted'; END IF;
  SET v_failed=FALSE;
  BEGIN
    DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_failed=TRUE;
    CALL sp_check_out(2,1,'2026-10-14 06:00:00',v_out);
  END;
  IF NOT v_failed THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: second checkout accepted'; END IF;
  SET v_failed=FALSE;
  BEGIN
    DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_failed=TRUE;
    CALL sp_record_payment(3,2,NULL,101,'CASH',NULL,'test-overpay',v_out);
  END;
  IF NOT v_failed THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: overpayment accepted'; END IF;
  SET v_failed=FALSE;
  BEGIN
    DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_failed=TRUE;
    CALL sp_decide_waiver(3,4,1,100,'Employee attempting approval');
  END;
  IF NOT v_failed THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: employee approval accepted'; END IF;
  SET v_failed=FALSE;
  BEGIN
    DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_failed=TRUE;
    CALL sp_decide_waiver(1,1,1,200,'Attempting a second decision');
  END;
  IF NOT v_failed THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: repeat decision accepted'; END IF;
  SET v_failed=FALSE;
  BEGIN
    DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_failed=TRUE;
    CALL sp_record_payment(2,1,NULL,79,'UPI','DEMO-UPI-001','seed-pay-01',v_out);
  END;
  IF NOT v_failed THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: mismatched retry accepted'; END IF;
  SELECT 'PASS: seven rejected invalid operations' AS result;
END$$
CALL sp_test_rejections()$$
DROP PROCEDURE sp_test_rejections$$
DELIMITER ;

-- 1. Vehicle history, with slot, address, rate, and any parking debt.
SET @plate='DL01AB1234';
SELECT s.session_id,v.registration_number,l.name,l.address,sl.slot_code,
       c.name AS category,s.entry_at,s.exit_at,s.hourly_rate,
       b.amount AS parking_fee,b.outstanding_amount
FROM vehicle v JOIN parking_session s USING(vehicle_id)
JOIN parking_location l USING(location_id)
JOIN parking_slot sl ON sl.slot_id=s.slot_id
JOIN vehicle_category c ON c.category_id=s.category_id
LEFT JOIN v_bill_balance b ON b.session_id=s.session_id
WHERE v.registration_number=@plate ORDER BY s.entry_at;

-- 2. Slot history and current availability. Bind these parameters in JDBC.
SET @slot=1;
SELECT s.session_id,v.registration_number,s.entry_at,s.exit_at
FROM parking_session s JOIN vehicle v USING(vehicle_id)
WHERE s.slot_id=@slot ORDER BY s.entry_at;
SELECT * FROM v_slot_availability ORDER BY location_id,slot_code;

-- 3. All unpaid fines for a plate across simulated locations (ADMIN view).
SELECT f.fine_id,f.location_id,f.reason,f.amount,f.waived_amount,
       f.paid_amount,f.outstanding_amount
FROM v_fine_balance f JOIN vehicle v USING(vehicle_id)
WHERE v.registration_number=@plate AND f.outstanding_amount>0;

-- 4. Admin pending approval queue. Pending requests do not reduce the balance.
SELECT w.waiver_id,f.location_id,v.registration_number,w.requested_amount,
       f.outstanding_amount,w.request_reason,u.display_name AS requested_by
FROM waiver_request w JOIN v_fine_balance f USING(fine_id)
JOIN vehicle v USING(vehicle_id) JOIN app_user u ON u.user_id=w.requested_by
WHERE w.status='PENDING' ORDER BY w.requested_at;

-- 5. Day-end. Half-open UTC boundaries for a local calendar day, no timezone
-- table installation required for these India-only v1 locations (UTC+05:30).
-- Change @report_day to CURRENT_DATE() in the desired local timezone to see
-- demo receipts/waivers recorded at import time.
SET @location=1;
SET @report_day=DATE('2026-10-15');
SET @start_utc=TIMESTAMP(@report_day)-INTERVAL 330 MINUTE;
SET @end_utc=@start_utc+INTERVAL 1 DAY;
SELECT @location AS location_id,@report_day AS local_day,
 (SELECT COUNT(*) FROM parking_session WHERE location_id=@location
   AND entry_at>=@start_utc AND entry_at<@end_utc) AS entries,
 (SELECT COUNT(*) FROM parking_session WHERE location_id=@location
   AND exit_at>=@start_utc AND exit_at<@end_utc) AS exits,
 (SELECT COUNT(*) FROM parking_session WHERE location_id=@location
   AND entry_at<@end_utc AND (exit_at IS NULL OR exit_at>=@end_utc)) AS occupied_at_day_end,
 (SELECT COALESCE(SUM(amount),0) FROM v_bill_balance WHERE location_id=@location
   AND issued_at>=@start_utc AND issued_at<@end_utc) AS parking_billed,
 (SELECT COALESCE(SUM(amount),0) FROM v_fine_balance WHERE location_id=@location
   AND issued_at>=@start_utc AND issued_at<@end_utc) AS fines_issued,
 (SELECT COALESCE(SUM(amount),0) FROM v_payment_receipt WHERE location_id=@location
   AND paid_at>=@start_utc AND paid_at<@end_utc) AS receipts,
 (SELECT COALESCE(SUM(w.approved_amount),0) FROM waiver_request w
   JOIN v_fine_balance f USING(fine_id) WHERE f.location_id=@location
   AND w.status='APPROVED' AND w.decided_at>=@start_utc AND w.decided_at<@end_utc) AS waivers_approved;
-- Expected historical campus day: entries=5, exits=4, occupied_at_day_end=1,
-- parking_billed=300. Receipts/fines/waivers appear on the actual import day.

-- Collection breakdown for the selected report day.
SELECT purpose,method,COUNT(*) AS receipts,SUM(amount) AS collected
FROM v_payment_receipt WHERE location_id=@location
  AND paid_at>=@start_utc AND paid_at<@end_utc GROUP BY purpose,method;
-- Current receivables are deliberately separate from day-end receipts.
SELECT 'PARKING' AS purpose,COALESCE(SUM(outstanding_amount),0) AS current_due
FROM v_bill_balance WHERE location_id=@location
UNION ALL
SELECT 'FINE',COALESCE(SUM(outstanding_amount),0)
FROM v_fine_balance WHERE location_id=@location;

-- 6. Audit trail for a fine (include its requests/payments via their IDs).
SELECT * FROM audit_log ORDER BY audit_id;
