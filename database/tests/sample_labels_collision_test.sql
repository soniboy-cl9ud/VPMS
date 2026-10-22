-- Owner-only disposable database check. Never load against the user's database.
USE vpms;
DELIMITER $$
CREATE PROCEDURE sp_sample_collision_test()
BEGIN
  DECLARE v_collision BIGINT UNSIGNED;
  DECLARE v_rejected BOOLEAN DEFAULT FALSE;
  IF @@port<>0 OR @@skip_networking<>1 OR
     (SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Refusing collision fixture outside isolated instance';
  END IF;
  INSERT INTO vehicle(registration_number,category_id) VALUES('DL08SA4101',1);
  SET v_collision=LAST_INSERT_ID();
  BEGIN
    DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_rejected=TRUE;
    CALL sp_finalize_sample_labels();
  END;
  IF NOT v_rejected OR EXISTS(SELECT 1 FROM sample_label_test_guard g JOIN vehicle v ON v.vehicle_id=g.vehicle_id
       WHERE v.registration_number<>g.old_plate)
      OR EXISTS(SELECT 1 FROM vpms_demo_case c JOIN parking_session s ON s.session_id=c.session_id
       JOIN sample_label_test_guard g ON g.vehicle_id=s.vehicle_id WHERE c.plate<>g.old_plate)
      OR EXISTS(SELECT 1 FROM audit_log WHERE action='RENAME_SAMPLE_VEHICLE') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='FAIL: conflicting sample registration must reject the whole rename';
  END IF;
  DELETE FROM vehicle WHERE vehicle_id=v_collision;
  SELECT 'PASS: conflicting registration rejected without partial rename or audit writes' AS result;
END$$
CALL sp_sample_collision_test()$$
DROP PROCEDURE sp_sample_collision_test$$
DELIMITER ;
