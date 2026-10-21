-- Run after demo_capacity.sql has been sourced twice. Saved counts precede second source.
USE vpms;
DELIMITER $$
CREATE PROCEDURE sp_demo_capacity_test()
BEGIN
  IF @@port<>0 OR @@skip_networking<>1 OR
     (SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Refusing demo assertions outside isolated test instance';
  END IF;
  IF @demo_sessions<>(SELECT COUNT(*) FROM parking_session) OR @demo_slots<>(SELECT COUNT(*) FROM parking_slot)
     OR @demo_payments<>(SELECT COUNT(*) FROM payment) OR @demo_audit<>(SELECT COUNT(*) FROM audit_log) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: repeated demo setup changed business data';
  END IF;
  IF EXISTS(SELECT 1 FROM parking_location l CROSS JOIN vehicle_category c WHERE l.code IN ('CAMPUS','MARKET')
      AND (SELECT COUNT(*) FROM parking_slot s WHERE s.location_id=l.location_id AND s.category_id=c.category_id)
          <CASE c.code WHEN 'TWO_WHEELER' THEN 40 WHEN 'LIGHT_FOUR_WHEELER' THEN 20 ELSE 10 END) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: demo capacity below 40/20/10';
  END IF;
  IF (SELECT COUNT(*) FROM vpms_demo_case c JOIN parking_session s ON s.session_id=c.session_id
        WHERE c.case_key LIKE 'ACTIVE-%' AND s.exit_at IS NULL)<>40
     OR (SELECT COUNT(*) FROM vpms_demo_case c JOIN parking_slot s ON s.slot_id=c.slot_id
        WHERE c.case_key LIKE 'DISABLED-%' AND s.is_enabled=0)<>10 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: occupied or maintenance demo examples missing';
  END IF;
  IF (SELECT COUNT(*) FROM vpms_demo_case c JOIN parking_session s ON s.session_id=c.session_id
      WHERE c.case_key LIKE 'ACTIVE-%' AND TIMESTAMPDIFF(MINUTE,s.entry_at,UTC_TIMESTAMP(6))>720)<>4 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: overdue demo examples missing';
  END IF;
  IF (SELECT COUNT(*) FROM parking_session s JOIN vehicle v ON v.vehicle_id=s.vehicle_id
       WHERE v.registration_number='DEMOHISTORY01' AND s.exit_at IS NOT NULL)<>2 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: cross-location history demo missing';
  END IF;
  IF (SELECT COUNT(*) FROM app_user WHERE username IN ('_vpms_demo_admin','_vpms_demo_campus','_vpms_demo_market') AND password_hash IS NOT NULL)>0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: usable demo passwords';
  END IF;
  SELECT 'PASS: 40/20/10 capacity, 40 occupied, 10 maintenance, four overdue, repeat-safe demo examples' AS result;
END$$
CALL sp_demo_capacity_test()$$
DROP PROCEDURE sp_demo_capacity_test$$
DELIMITER ;
