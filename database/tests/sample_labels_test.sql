USE vpms;
DELIMITER $$
CREATE PROCEDURE sp_sample_labels_test()
BEGIN
  IF @@port<>0 OR @@skip_networking<>1 OR
     (SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Refusing sample label assertions outside isolated instance';
  END IF;
  IF EXISTS(SELECT 1 FROM sample_label_test_guard g JOIN vehicle v ON v.vehicle_id=g.vehicle_id WHERE v.registration_number<>g.new_plate)
     OR EXISTS(SELECT 1 FROM vpms_demo_case c JOIN parking_session s ON s.session_id=c.session_id
       JOIN sample_label_test_guard g ON g.vehicle_id=s.vehicle_id WHERE c.plate<>g.new_plate) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: sample identity/history links not preserved';
  END IF;
  IF @sample_sessions<>(SELECT COUNT(*) FROM parking_session) OR @sample_bills<>(SELECT SUM(amount) FROM parking_bill)
     OR @sample_payments<>(SELECT SUM(amount) FROM payment) OR @sample_fines<>(SELECT SUM(amount) FROM fine)
     OR @sample_waivers<>(SELECT SUM(approved_amount) FROM waiver_request) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: sample rename changed visits or money';
  END IF;
  IF (SELECT COUNT(*) FROM audit_log WHERE action='RENAME_SAMPLE_VEHICLE')<>6 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: sample rename audit duplicated or missing';
  END IF;
  SELECT 'PASS: realistic sample IDs, preserved vehicle/history/money links, repeat-safe rename audit' AS result;
END$$
CALL sp_sample_labels_test()$$
DROP PROCEDURE sp_sample_labels_test$$
DELIMITER ;
