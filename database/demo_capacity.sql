-- ADDITIVE synthetic presentation data. Close VPMS; run as schema owner after migrations 001 and 002.
-- Minimum per existing CAMPUS/MARKET location: 40 bikes, 20 light cars, 10 heavy vehicles.
-- Never deletes records, changes existing passwords, or takes over a user's existing slot/visit.
USE vpms;
SET time_zone='+00:00';
CREATE TABLE IF NOT EXISTS vpms_demo_slot (
  slot_id BIGINT UNSIGNED PRIMARY KEY,
  FOREIGN KEY(slot_id) REFERENCES parking_slot(slot_id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS vpms_demo_case (
  case_key VARCHAR(80) PRIMARY KEY,
  location_id BIGINT UNSIGNED NOT NULL,
  slot_id BIGINT UNSIGNED NULL,
  plate VARCHAR(20) NULL,
  entry_at DATETIME(6) NULL,
  session_id BIGINT UNSIGNED NULL,
  completed BOOLEAN NOT NULL DEFAULT FALSE,
  FOREIGN KEY(location_id) REFERENCES parking_location(location_id),
  FOREIGN KEY(slot_id) REFERENCES parking_slot(slot_id),
  FOREIGN KEY(session_id) REFERENCES parking_session(session_id)
) ENGINE=InnoDB;
DELIMITER $$
DROP PROCEDURE IF EXISTS sp_vpms_demo_visit$$
CREATE PROCEDURE sp_vpms_demo_visit(IN p_key VARCHAR(80),IN p_location BIGINT UNSIGNED,
  IN p_category SMALLINT UNSIGNED,IN p_plate VARCHAR(20),IN p_age_minutes INT,
  IN p_duration_minutes INT,IN p_payment VARCHAR(10),IN p_actor BIGINT UNSIGNED)
main: BEGIN
  DECLARE v_slot BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_session BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_entry DATETIME(6);
  DECLARE v_bill BIGINT UNSIGNED;
  DECLARE v_receipt BIGINT UNSIGNED;
  DECLARE v_amount DECIMAL(12,2);
  IF EXISTS(SELECT 1 FROM vpms_demo_case WHERE case_key=p_key AND completed=1) THEN LEAVE main; END IF;
  SELECT slot_id,entry_at INTO v_slot,v_entry FROM vpms_demo_case WHERE case_key=p_key;
  IF v_slot IS NULL THEN
    IF EXISTS(SELECT 1 FROM vehicle WHERE registration_number=p_plate)
       AND NOT EXISTS(SELECT 1 FROM vpms_demo_case WHERE plate=p_plate) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Reserved sample registration already exists; inspect before setup';
    END IF;
    -- Only slots created by this script, with no existing history, can become examples.
    SELECT sl.slot_id INTO v_slot FROM parking_slot sl JOIN vpms_demo_slot d ON d.slot_id=sl.slot_id
      WHERE sl.location_id=p_location AND sl.category_id=p_category AND sl.is_enabled=1
        AND NOT EXISTS(SELECT 1 FROM parking_session s WHERE s.slot_id=sl.slot_id)
        AND NOT EXISTS(SELECT 1 FROM vpms_demo_case c WHERE c.slot_id=sl.slot_id)
      ORDER BY sl.slot_code LIMIT 1;
    IF v_slot IS NULL THEN LEAVE main; END IF;
    SET v_entry=TIMESTAMPADD(MINUTE,-p_age_minutes,UTC_TIMESTAMP(6));
    INSERT INTO vpms_demo_case(case_key,location_id,slot_id,plate,entry_at)
      VALUES(p_key,p_location,v_slot,p_plate,v_entry);
  END IF;
  SELECT s.session_id INTO v_session FROM parking_session s JOIN vehicle v ON v.vehicle_id=s.vehicle_id
    WHERE s.slot_id=v_slot AND v.registration_number=p_plate AND s.entry_at=v_entry LIMIT 1;
  IF v_session IS NULL THEN
    IF EXISTS(SELECT 1 FROM parking_session WHERE slot_id=v_slot) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Demo slot changed; inspect before continuing';
    END IF;
    CALL sp_check_in(p_actor,p_location,p_plate,p_category,v_slot,v_entry,v_session);
  END IF;
  UPDATE vpms_demo_case SET session_id=v_session WHERE case_key=p_key;
  IF p_duration_minutes>0 THEN
    IF EXISTS(SELECT 1 FROM parking_session WHERE session_id=v_session AND exit_at IS NULL) THEN
      CALL sp_check_out(p_actor,v_session,TIMESTAMPADD(MINUTE,p_duration_minutes,v_entry),v_bill);
    END IF;
    SELECT bill_id,amount INTO v_bill,v_amount FROM parking_bill WHERE session_id=v_session;
    IF p_payment='PARTIAL' THEN SET v_amount=ROUND(v_amount/2,2); END IF;
    IF p_payment IN ('FULL','PARTIAL') THEN
      CALL sp_record_payment(p_actor,v_bill,NULL,v_amount,
        IF(p_payment='FULL','CASH','UPI'),IF(p_payment='FULL',NULL,CONCAT('DEMO-',p_key)),
        CONCAT('demo-v09-',p_key),v_receipt);
    END IF;
  END IF;
  UPDATE vpms_demo_case SET completed=1 WHERE case_key=p_key;
END$$

DROP PROCEDURE IF EXISTS sp_vpms_demo_fines$$
CREATE PROCEDURE sp_vpms_demo_fines(IN p_location BIGINT UNSIGNED,IN p_employee BIGINT UNSIGNED,
  IN p_admin BIGINT UNSIGNED)
main: BEGIN
  DECLARE v_key VARCHAR(80);
  DECLARE v_session BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_fine BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_waiver BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_payment BIGINT UNSIGNED;
  SET v_key=CONCAT('FINES-',p_location);
  IF EXISTS(SELECT 1 FROM vpms_demo_case WHERE case_key=v_key AND completed=1) THEN LEAVE main; END IF;
  SELECT session_id INTO v_session FROM vpms_demo_case WHERE case_key=CONCAT('ACTIVE-',p_location,'-2-1');
  IF v_session IS NULL THEN LEAVE main; END IF;
  INSERT IGNORE INTO vpms_demo_case(case_key,location_id,session_id) VALUES(v_key,p_location,v_session);
  SELECT fine_id INTO v_fine FROM fine WHERE session_id=v_session AND reason='DEMO: boundary violation, partial relief example' LIMIT 1;
  IF v_fine IS NULL THEN CALL sp_issue_fine(p_employee,v_session,500,'DEMO: boundary violation, partial relief example',v_fine); END IF;
  SELECT waiver_id INTO v_waiver FROM waiver_request WHERE fine_id=v_fine AND request_reason='DEMO: faded markings' LIMIT 1;
  IF v_waiver IS NULL THEN CALL sp_request_waiver(p_employee,v_fine,300,'DEMO: faded markings',v_waiver); END IF;
  IF EXISTS(SELECT 1 FROM waiver_request WHERE waiver_id=v_waiver AND status='PENDING') THEN
    CALL sp_decide_waiver(p_admin,v_waiver,1,200,'DEMO: partial relief approved');
  END IF;
  CALL sp_record_payment(p_employee,NULL,v_fine,100,'CARD',CONCAT('DEMO-FINE-',p_location),CONCAT('demo-v09-fine-',p_location),v_payment);
  SET v_fine=NULL;SET v_waiver=NULL;
  SELECT fine_id INTO v_fine FROM fine WHERE session_id=v_session AND reason='DEMO: ticket inspection, pending review example' LIMIT 1;
  IF v_fine IS NULL THEN CALL sp_issue_fine(p_employee,v_session,100,'DEMO: ticket inspection, pending review example',v_fine); END IF;
  IF NOT EXISTS(SELECT 1 FROM waiver_request WHERE fine_id=v_fine) THEN
    CALL sp_request_waiver(p_employee,v_fine,50,'DEMO: pending review for presentation',v_waiver);
  END IF;
  UPDATE vpms_demo_case SET completed=1 WHERE case_key=v_key;
END$$

DROP PROCEDURE IF EXISTS sp_vpms_load_demo_capacity$$
CREATE PROCEDURE sp_vpms_load_demo_capacity()
BEGIN
  DECLARE v_admin BIGINT UNSIGNED;
  DECLARE v_employee BIGINT UNSIGNED;
  DECLARE v_location BIGINT UNSIGNED;
  DECLARE v_category SMALLINT UNSIGNED;
  DECLARE v_target INT;
  DECLARE v_count INT;
  DECLARE v_owned INT;
  DECLARE v_demo_min INT;
  DECLARE v_number INT;
  DECLARE v_site INT DEFAULT 1;
  DECLARE v_i INT;
  DECLARE v_limit INT;
  DECLARE v_slot BIGINT UNSIGNED;
  DECLARE v_code VARCHAR(20);
  DECLARE v_prefix CHAR(1);
  DECLARE v_category_code VARCHAR(30);
  DECLARE v_key VARCHAR(80);
  DECLARE v_plate VARCHAR(20);
  IF NOT EXISTS(SELECT 1 FROM schema_version WHERE version='1.2.0') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Install migrations 001 and 002 before demo setup';
  END IF;
  IF (SELECT COUNT(*) FROM parking_location WHERE code IN ('CAMPUS','MARKET') AND is_active=1)<>2 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Demo setup requires the two active seeded locations';
  END IF;
  -- NULL password hashes mean these named synthetic actors cannot sign in.
  INSERT IGNORE INTO app_user(username,display_name,role,password_hash)
    VALUES('_vpms_demo_admin','Karan Mehta','ADMIN',NULL),
          ('_vpms_demo_campus','Arjun Singh','EMPLOYEE',NULL),
          ('_vpms_demo_market','Meera Kapoor','EMPLOYEE',NULL);
  IF (SELECT COUNT(*) FROM app_user WHERE username IN ('_vpms_demo_admin','_vpms_demo_campus','_vpms_demo_market')
       AND password_hash IS NULL AND is_active=1
       AND role=IF(username='_vpms_demo_admin','ADMIN','EMPLOYEE'))<>3 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Reserved demo accounts differ; no passwords or roles were changed';
  END IF;
  SELECT user_id INTO v_admin FROM app_user WHERE username='_vpms_demo_admin';
  WHILE v_site<=2 DO
    SELECT location_id INTO v_location FROM parking_location WHERE code=IF(v_site=1,'CAMPUS','MARKET');
    SELECT user_id INTO v_employee FROM app_user WHERE username=IF(v_site=1,'_vpms_demo_campus','_vpms_demo_market');
    INSERT IGNORE INTO user_location(user_id,location_id) VALUES(v_employee,v_location);
    SET v_category=1;
    WHILE v_category<=3 DO
      SET v_category_code=ELT(v_category,'TWO_WHEELER','LIGHT_FOUR_WHEELER','HEAVY_FOUR_WHEELER');
      IF NOT EXISTS(SELECT 1 FROM vehicle_category WHERE category_id=v_category AND code=v_category_code) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Seed category IDs differ; inspect demo setup';
      END IF;
      SET v_target=ELT(v_category,40,20,10);SET v_prefix=ELT(v_category,'B','C','H');
      SELECT COUNT(*) INTO v_count FROM parking_slot WHERE location_id=v_location AND category_id=v_category;
      SELECT COUNT(*) INTO v_owned FROM parking_slot s JOIN vpms_demo_slot d ON d.slot_id=s.slot_id
        WHERE s.location_id=v_location AND s.category_id=v_category;
      -- Reserve enough newly owned slots for examples without reusing a user's slots.
      SET v_demo_min=ELT(v_category,15,9,3);
      SET v_number=1;
      WHILE v_count<v_target OR v_owned<v_demo_min DO
        SET v_code=CONCAT(v_prefix,'-',IF(v_number<10,CONCAT('0',v_number),CAST(v_number AS CHAR)));
        IF NOT EXISTS(SELECT 1 FROM parking_slot WHERE location_id=v_location AND slot_code=v_code) THEN
          CALL sp_add_slot(v_admin,v_location,v_code,v_category_code,v_slot);
          INSERT IGNORE INTO vpms_demo_slot(slot_id) VALUES(v_slot);
          SET v_count=v_count+1;SET v_owned=v_owned+1;
        END IF;
        SET v_number=v_number+1;
        IF v_number>10000 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='No free demo slot codes'; END IF;
      END WHILE;
      -- Five empty maintenance examples per site: two bikes, two light cars, one heavy.
      SET v_i=1;SET v_limit=IF(v_category=3,1,2);
      WHILE v_i<=v_limit DO
        SET v_key=CONCAT('DISABLED-',v_location,'-',v_category,'-',v_i);
        IF NOT EXISTS(SELECT 1 FROM vpms_demo_case WHERE case_key=v_key) THEN
          SET v_slot=NULL;
          SELECT sl.slot_id INTO v_slot FROM parking_slot sl JOIN vpms_demo_slot d ON d.slot_id=sl.slot_id
            WHERE sl.location_id=v_location AND sl.category_id=v_category AND sl.is_enabled=1
              AND NOT EXISTS(SELECT 1 FROM parking_session s WHERE s.slot_id=sl.slot_id)
              AND NOT EXISTS(SELECT 1 FROM vpms_demo_case c WHERE c.slot_id=sl.slot_id)
            ORDER BY sl.slot_code DESC LIMIT 1;
          IF v_slot IS NOT NULL THEN
            CALL sp_set_slot_enabled(v_admin,v_location,v_slot,0);
            INSERT INTO vpms_demo_case(case_key,location_id,slot_id,completed) VALUES(v_key,v_location,v_slot,1);
          END IF;
        END IF;
        SET v_i=v_i+1;
      END WHILE;
      SET v_i=1;SET v_limit=ELT(v_category,12,6,2);
      WHILE v_i<=v_limit DO
        SET v_key=CONCAT('ACTIVE-',v_location,'-',v_category,'-',v_i);
        SET v_plate=CONCAT(CASE
          WHEN v_site=1 AND v_category=1 THEN 'DL08SA'
          WHEN v_site=2 AND v_category=1 THEN 'DL09SB'
          WHEN v_site=1 AND v_category=2 THEN 'DL01CA'
          WHEN v_site=2 AND v_category=2 THEN 'DL02CB'
          WHEN v_site=1 THEN 'HR38HA' ELSE 'HR55HB' END,
          ELT(v_category,4000,5000,6000)+v_site*100+v_i);
        CALL sp_vpms_demo_visit(v_key,v_location,v_category,v_plate,
          IF(v_i=1 AND v_category>=2,IF(v_category=2,795,870),20+v_i*25),0,'NONE',v_employee);
        SET v_i=v_i+1;
      END WHILE;
      SET v_category=v_category+1;
    END WHILE;
    -- One plate visits both locations on separate days; plus a partly paid bike bill.
    CALL sp_vpms_demo_visit(CONCAT('HISTORY-',v_location),v_location,2,'DL03CT7301',
      IF(v_site=1,4320,2880),90,'FULL',v_employee);
    CALL sp_vpms_demo_visit(CONCAT('PARTIAL-',v_location),v_location,1,IF(v_site=1,'UP16BA7401','HR26BB7402'),360,75,'PARTIAL',v_employee);
    CALL sp_vpms_demo_fines(v_location,v_employee,v_admin);
    SET v_site=v_site+1;
  END WHILE;
  SELECT 'Demo capacity ready: minimum 40/20/10 per site; examples never overwrite user records' AS result;
END$$
CALL sp_vpms_load_demo_capacity()$$
DROP PROCEDURE sp_vpms_load_demo_capacity$$
DROP PROCEDURE sp_vpms_demo_visit$$
DROP PROCEDURE sp_vpms_demo_fines$$
DELIMITER ;
SELECT l.code,c.code AS category,COUNT(*) AS slots
  FROM parking_slot s JOIN parking_location l ON l.location_id=s.location_id
  JOIN vehicle_category c ON c.category_id=s.category_id WHERE l.code IN ('CAMPUS','MARKET')
  GROUP BY l.code,c.code ORDER BY l.code,c.code;
SELECT l.code,s.availability,COUNT(*) AS slots FROM v_slot_availability s
  JOIN parking_location l ON l.location_id=s.location_id WHERE l.code IN ('CAMPUS','MARKET')
  GROUP BY l.code,s.availability ORDER BY l.code,s.availability;
