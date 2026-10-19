-- MUTATING integration fixture. ONLY for a disposable, isolated MySQL test instance.
-- The runner must create overstay_test_guard before the migration. Never run on vpms/MySQL84.
USE vpms;
SET time_zone='+00:00';
DELIMITER $$
DROP PROCEDURE IF EXISTS sp_test_overstay$$
CREATE PROCEDURE sp_test_overstay()
BEGIN
  DECLARE v_case INT DEFAULT 0;
  DECLARE v_session BIGINT UNSIGNED;
  DECLARE v_bill BIGINT UNSIGNED;
  DECLARE v_fine BIGINT UNSIGNED;
  DECLARE v_payment BIGINT UNSIGNED;
  DECLARE v_waiver BIGINT UNSIGNED;
  DECLARE v_seconds BIGINT;
  DECLARE v_microseconds INT;
  DECLARE v_expected INT;
  DECLARE v_entry DATETIME(6);
  DECLARE v_failed BOOLEAN;
  DECLARE v_count BIGINT;
  -- @@port=0 and a runner-owned marker refuse use against the normal server.
  IF @@port<>0 OR @@skip_networking<>1 OR
     (SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Refusing overstay fixture outside the isolated test instance';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM schema_version WHERE version='1.1.0') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Missing migration';
  END IF;
  IF EXISTS(SELECT 1 FROM parking_session WHERE maximum_stay_hours IS NOT NULL) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Baseline visits were changed by migration';
  END IF;
  IF (SELECT COUNT(*) FROM parking_bill)<>8 OR (SELECT SUM(amount) FROM parking_bill)<>730.00
     OR (SELECT SUM(amount) FROM fine)<>1100.00 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Migration changed historical money';
  END IF;
  SELECT 'PASS: legacy visits and money preserved' AS result;
  SET v_entry=UTC_TIMESTAMP(6)-INTERVAL 2 DAY;
  WHILE v_case<8 DO
    SET v_seconds=CASE v_case WHEN 0 THEN 0 WHEN 1 THEN 43199 WHEN 2 THEN 43200
      WHEN 3 THEN 43200 WHEN 4 THEN 43260 WHEN 5 THEN 46800 WHEN 6 THEN 46800 ELSE 86400 END;
    SET v_microseconds=CASE v_case WHEN 1 THEN 999999 WHEN 3 THEN 1 WHEN 6 THEN 1 ELSE 0 END;
    SET v_expected=CASE v_case WHEN 0 THEN 0 WHEN 1 THEN 0 WHEN 2 THEN 0
      WHEN 3 THEN 1 WHEN 4 THEN 1 WHEN 5 THEN 1 WHEN 6 THEN 2 ELSE 12 END;
    INSERT INTO parking_slot(slot_id,location_id,category_id,slot_code) VALUES(9000+v_case,1,2,CONCAT('TEST-',v_case));
    CALL sp_check_in(2,1,CONCAT('OVERSTAY',v_case),2,9000+v_case,v_entry,v_session);
    IF (SELECT maximum_stay_hours FROM parking_session WHERE session_id=v_session)<>12
       OR (SELECT overstay_fine_per_interval FROM parking_session WHERE session_id=v_session)<>50 THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Missing policy snapshot';
    END IF;
    CALL sp_check_out(2,v_session,v_entry+INTERVAL v_seconds SECOND+INTERVAL v_microseconds MICROSECOND,v_bill);
    IF (SELECT COUNT(*) FROM fine WHERE session_id=v_session AND kind='OVERSTAY')<>IF(v_expected=0,0,1)
       OR COALESCE((SELECT amount FROM fine WHERE session_id=v_session AND kind='OVERSTAY'),0)<>v_expected*50
       OR COALESCE((SELECT billed_intervals FROM fine WHERE session_id=v_session AND kind='OVERSTAY'),0)<>v_expected THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Overstay boundary mismatch';
    END IF;
    IF (SELECT availability FROM v_slot_availability WHERE slot_id=9000+v_case)<>'AVAILABLE' THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Checkout did not free slot';
    END IF;
    SET v_count=(SELECT COUNT(*) FROM fine);
    SET v_failed=FALSE;
    BEGIN
      DECLARE CONTINUE HANDLER FOR SQLSTATE '45000' SET v_failed=TRUE;
      CALL sp_check_out(2,v_session,UTC_TIMESTAMP(6),v_bill);
    END;
    IF NOT v_failed OR (SELECT COUNT(*) FROM fine)<>v_count THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Repeated checkout created another fine';
    END IF;
    SET v_case=v_case+1;
  END WHILE;
  SELECT 'PASS: eight boundaries, duplicate rejection, slot release' AS result;
  INSERT INTO parking_slot(slot_id,location_id,category_id,slot_code) VALUES(9010,1,2,'SNAPSHOT');
  CALL sp_check_in(2,1,'SNAPSHOT9001',2,9010,v_entry,v_session);
  UPDATE parking_location SET maximum_stay_hours=8,overstay_interval_minutes=30,overstay_fine_per_interval=25.50
    WHERE location_id=1;
  CALL sp_check_out(2,v_session,v_entry+INTERVAL 13 HOUR,v_bill);
  IF (SELECT amount FROM fine WHERE session_id=v_session AND kind='OVERSTAY')<>50 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Location edit repriced existing visit';
  END IF;
  CALL sp_check_in(2,1,'CUSTOM9001',2,9010,v_entry+INTERVAL 13 HOUR,v_session);
  CALL sp_check_out(2,v_session,v_entry+INTERVAL 21 HOUR+INTERVAL 1801 SECOND,v_bill);
  IF (SELECT amount FROM fine WHERE session_id=v_session AND kind='OVERSTAY')<>51.00 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Custom interval calculation mismatch';
  END IF;
  SELECT fine_id INTO v_fine FROM fine WHERE session_id=v_session AND kind='OVERSTAY';
  CALL sp_record_payment(2,NULL,v_fine,10,'CASH',NULL,'overstay-test-pay',v_payment);
  CALL sp_request_waiver(2,v_fine,20,'Synthetic exception',v_waiver);
  CALL sp_decide_waiver(1,v_waiver,TRUE,20,'Synthetic approval');
  IF (SELECT outstanding_amount FROM v_fine_balance WHERE fine_id=v_fine)<>21.00 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Fine payment/waiver balance mismatch';
  END IF;
  UPDATE parking_location SET maximum_stay_hours=12,overstay_interval_minutes=60,overstay_fine_per_interval=50
    WHERE location_id=1;
  SELECT 'PASS: policy snapshots, custom intervals, partial payment and waiver' AS result;
  -- The original seed's active session predates migration: even a long stay is exempt.
  CALL sp_check_out(2,9,UTC_TIMESTAMP(6),v_bill);
  IF EXISTS(SELECT 1 FROM fine WHERE session_id=9 AND kind='OVERSTAY') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Retroactive fine on legacy visit';
  END IF;
  -- Force a unique-fine failure after the bill has been inserted.
  INSERT INTO parking_slot(slot_id,location_id,category_id,slot_code) VALUES(9011,1,2,'ROLLBACK');
  CALL sp_check_in(2,1,'ROLLBACK9001',2,9011,v_entry,v_session);
  INSERT INTO fine(session_id,reason,amount,issued_by,kind,billed_intervals)
    VALUES(v_session,'Synthetic unique-key collision',50,2,'OVERSTAY',1);
  SET v_count=(SELECT COUNT(*) FROM audit_log);
  SET v_failed=FALSE;
  BEGIN
    DECLARE CONTINUE HANDLER FOR 1062 SET v_failed=TRUE;
    CALL sp_check_out(2,v_session,v_entry+INTERVAL 13 HOUR,v_bill);
  END;
  IF NOT v_failed OR EXISTS(SELECT 1 FROM parking_bill WHERE session_id=v_session)
     OR (SELECT exit_at FROM parking_session WHERE session_id=v_session) IS NOT NULL
     OR (SELECT COUNT(*) FROM audit_log)<>v_count THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Bill/fine failure did not roll back checkout';
  END IF;
  IF EXISTS(SELECT 1 FROM fine f WHERE kind='OVERSTAY' AND NOT EXISTS(
      SELECT 1 FROM audit_log a WHERE a.action='ISSUE_FINE' AND a.entity_id=f.fine_id
        AND a.entity_type='FINE') AND f.session_id<>v_session) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Missing automatic fine audit';
  END IF;
  SELECT 'PASS: legacy exemption, unique auto-fine, atomic rollback, fine audit' AS result;
END$$
CALL sp_test_overstay()$$
DROP PROCEDURE sp_test_overstay$$
DELIMITER ;
