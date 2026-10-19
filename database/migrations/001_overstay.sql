-- VPMS schema 1.0.0 -> 1.1.0. Run as the schema owner with the application CLOSED.
-- No tables/history/passwords are dropped. Existing visits remain exempt.
-- MySQL DDL commits independently. Take a private backup first; see docs/OVERSTAY.md.
-- Each table ALTER is atomic. Rerunning this file completes/reinstalls the same migration.
USE vpms;
SET time_zone = '+00:00';
SET SESSION sql_mode = 'STRICT_TRANS_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';
DELIMITER $$
DROP PROCEDURE IF EXISTS sp_install_overstay_v1$$
CREATE PROCEDURE sp_install_overstay_v1()
SQL SECURITY DEFINER
BEGIN
  IF NOT EXISTS(SELECT 1 FROM schema_version WHERE version='1.0.0') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Install the baseline schema before the overstay migration';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='vpms'
                AND table_name='parking_location' AND column_name='maximum_stay_hours') THEN
    ALTER TABLE parking_location
      ADD maximum_stay_hours INT UNSIGNED NOT NULL DEFAULT 12,
      ADD overstay_interval_minutes INT UNSIGNED NOT NULL DEFAULT 60,
      ADD overstay_fine_per_interval DECIMAL(10,2) NOT NULL DEFAULT 50.00,
      ADD CONSTRAINT ck_location_overstay CHECK (maximum_stay_hours BETWEEN 1 AND 8760
        AND overstay_interval_minutes BETWEEN 1 AND 525600 AND overstay_fine_per_interval>0);
  END IF;
  IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='vpms'
                AND table_name='parking_session' AND column_name='maximum_stay_hours') THEN
    ALTER TABLE parking_session
      ADD maximum_stay_hours INT UNSIGNED NULL DEFAULT NULL,
      ADD overstay_interval_minutes INT UNSIGNED NULL DEFAULT NULL,
      ADD overstay_fine_per_interval DECIMAL(10,2) NULL DEFAULT NULL,
      ADD CONSTRAINT ck_session_overstay CHECK (
        (maximum_stay_hours IS NULL AND overstay_interval_minutes IS NULL AND overstay_fine_per_interval IS NULL)
        OR (maximum_stay_hours IS NOT NULL AND overstay_interval_minutes IS NOT NULL
          AND overstay_fine_per_interval IS NOT NULL AND maximum_stay_hours BETWEEN 1 AND 8760
          AND overstay_interval_minutes BETWEEN 1 AND 525600 AND overstay_fine_per_interval>0));
  END IF;
  IF NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='vpms'
                AND table_name='fine' AND column_name='kind') THEN
    ALTER TABLE fine
      ADD kind ENUM('MANUAL','OVERSTAY') NOT NULL DEFAULT 'MANUAL',
      ADD billed_intervals INT UNSIGNED NULL,
      ADD overstay_session_id BIGINT UNSIGNED GENERATED ALWAYS AS
        (CASE WHEN kind='OVERSTAY' THEN session_id ELSE NULL END) STORED,
      ADD UNIQUE KEY uq_overstay_session(overstay_session_id),
      ADD CONSTRAINT ck_fine_intervals CHECK ((kind='MANUAL' AND billed_intervals IS NULL)
        OR (kind='OVERSTAY' AND billed_intervals IS NOT NULL AND billed_intervals>0));
  END IF;
END$$
CALL sp_install_overstay_v1()$$
DROP PROCEDURE sp_install_overstay_v1$$
DROP PROCEDURE IF EXISTS sp_check_in$$
CREATE PROCEDURE sp_check_in(IN p_actor BIGINT UNSIGNED, IN p_location BIGINT UNSIGNED,
  IN p_plate VARCHAR(20), IN p_category SMALLINT UNSIGNED,
  IN p_slot BIGINT UNSIGNED, IN p_entry DATETIME(6), OUT p_session BIGINT UNSIGNED)
SQL SECURITY DEFINER
BEGIN
  DECLARE v_vehicle BIGINT UNSIGNED;
  DECLARE v_category SMALLINT UNSIGNED;
  DECLARE v_rate BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_hourly DECIMAL(10,2);
  DECLARE v_enabled BOOLEAN DEFAULT NULL;
  DECLARE v_plate VARCHAR(20);
  DECLARE v_maximum INT UNSIGNED;
  DECLARE v_interval INT UNSIGNED;
  DECLARE v_fine_rate DECIMAL(10,2);
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET p_session=NULL;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  CALL sp_assert_access(p_actor,p_location,0);
  SET v_plate=UPPER(REPLACE(REPLACE(TRIM(p_plate),' ',''),'-',''));
  IF p_entry IS NULL OR p_entry>UTC_TIMESTAMP(6) OR v_plate IS NULL
     OR v_plate NOT REGEXP '^[A-Z0-9]{4,20}$' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid plate or entry time';
  END IF;
  SELECT sl.is_enabled,l.maximum_stay_hours,l.overstay_interval_minutes,l.overstay_fine_per_interval
    INTO v_enabled,v_maximum,v_interval,v_fine_rate FROM parking_slot sl
    JOIN parking_location l ON l.location_id=sl.location_id
    WHERE sl.slot_id=p_slot AND sl.location_id=p_location
      AND sl.category_id=p_category AND l.is_active=1 FOR UPDATE;
  IF v_enabled IS NULL OR v_enabled=0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Slot unavailable or wrong location/category';
  END IF;
  INSERT INTO vehicle(registration_number,category_id) VALUES(v_plate,p_category)
    ON DUPLICATE KEY UPDATE vehicle_id=LAST_INSERT_ID(vehicle_id);
  SET v_vehicle=LAST_INSERT_ID();
  SELECT category_id INTO v_category FROM vehicle WHERE vehicle_id=v_vehicle FOR UPDATE;
  IF v_category<>p_category THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Vehicle category does not match';
  END IF;
  -- Also blocks overlapping historical visits if a backdated entry is attempted.
  IF EXISTS(SELECT 1 FROM parking_session WHERE vehicle_id=v_vehicle
      AND (exit_at IS NULL OR exit_at>p_entry)) OR
     EXISTS(SELECT 1 FROM parking_session WHERE slot_id=p_slot
      AND (exit_at IS NULL OR exit_at>p_entry)) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Vehicle or slot already occupied at this time';
  END IF;
  SELECT rate_id,hourly_rate INTO v_rate,v_hourly FROM parking_rate
    WHERE location_id=p_location AND category_id=p_category AND effective_from<=p_entry
    ORDER BY effective_from DESC LIMIT 1;
  IF v_rate IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='No applicable parking rate';
  END IF;
  INSERT INTO parking_session(vehicle_id,location_id,category_id,slot_id,rate_id,
    hourly_rate,entry_at,entered_by,maximum_stay_hours,overstay_interval_minutes,overstay_fine_per_interval)
    VALUES(v_vehicle,p_location,p_category,p_slot,v_rate,v_hourly,p_entry,p_actor,
           v_maximum,v_interval,v_fine_rate);
  SET p_session=LAST_INSERT_ID();
  INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
    VALUES(p_actor,p_location,'CHECK_IN','SESSION',p_session,
           JSON_OBJECT('plate',v_plate,'slot_id',p_slot,'entry_at',p_entry,
             'maximum_stay_hours',v_maximum,'overstay_interval_minutes',v_interval,
             'overstay_fine_per_interval',v_fine_rate));
  COMMIT;
END$$

DROP PROCEDURE IF EXISTS sp_check_out$$
CREATE PROCEDURE sp_check_out(IN p_actor BIGINT UNSIGNED, IN p_session BIGINT UNSIGNED,
  IN p_exit DATETIME(6), OUT p_bill BIGINT UNSIGNED)
SQL SECURITY DEFINER
BEGIN
  DECLARE v_location BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_entry DATETIME(6);
  DECLARE v_exit DATETIME(6);
  DECLARE v_hourly DECIMAL(10,2);
  DECLARE v_hours INT UNSIGNED;
  DECLARE v_maximum INT UNSIGNED;
  DECLARE v_interval INT UNSIGNED;
  DECLARE v_fine_rate DECIMAL(10,2);
  DECLARE v_extra BIGINT;
  DECLARE v_intervals BIGINT UNSIGNED DEFAULT 0;
  DECLARE v_fine BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_fine_amount DECIMAL(12,2) DEFAULT 0;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET p_bill=NULL;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  SELECT location_id,entry_at,exit_at,hourly_rate,maximum_stay_hours,
         overstay_interval_minutes,overstay_fine_per_interval
    INTO v_location,v_entry,v_exit,v_hourly,v_maximum,v_interval,v_fine_rate
    FROM parking_session WHERE session_id=p_session FOR UPDATE;
  CALL sp_assert_access(p_actor,v_location,0);
  IF v_location IS NULL OR v_exit IS NOT NULL OR p_exit IS NULL
     OR p_exit<v_entry OR p_exit>UTC_TIMESTAMP(6) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid session or exit time';
  END IF;
  -- Integer ceiling avoids DECIMAL division rounding away tiny overruns.
  SET v_hours=GREATEST(1,(TIMESTAMPDIFF(MICROSECOND,v_entry,p_exit)+3599999999) DIV 3600000000);
  UPDATE parking_session SET exit_at=p_exit,exited_by=p_actor WHERE session_id=p_session;
  INSERT INTO parking_bill(session_id,billed_hours,amount,issued_at)
    VALUES(p_session,v_hours,v_hours*v_hourly,p_exit);
  SET p_bill=LAST_INSERT_ID();
  -- Only the duration strictly beyond the snapshotted limit incurs a fine.
  -- Do not call sp_issue_fine here: its START TRANSACTION would break atomic checkout.
  IF v_maximum IS NOT NULL THEN
    SET v_extra=TIMESTAMPDIFF(MICROSECOND,v_entry,p_exit);
    IF v_extra>v_maximum*3600000000 THEN
      SET v_extra=v_extra-v_maximum*3600000000;
      SET v_intervals=(v_extra+v_interval*60000000-1) DIV (v_interval*60000000);
      SET v_fine_amount=v_intervals*v_fine_rate;
      INSERT INTO fine(session_id,reason,amount,issued_by,issued_at,kind,billed_intervals)
        VALUES(p_session,CONCAT('Overstay beyond ',v_maximum,' hours: ',v_intervals,
               ' started extra intervals of ',v_interval,' minutes'),
               v_fine_amount,p_actor,p_exit,'OVERSTAY',v_intervals);
      SET v_fine=LAST_INSERT_ID();
      INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
        VALUES(p_actor,v_location,'ISSUE_FINE','FINE',v_fine,
          JSON_OBJECT('kind','OVERSTAY','session_id',p_session,'amount',v_fine_amount,
                      'intervals',v_intervals,'interval_minutes',v_interval,'rate',v_fine_rate));
    END IF;
  END IF;
  INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
    VALUES(p_actor,v_location,'CHECK_OUT','SESSION',p_session,
           JSON_OBJECT('exit_at',p_exit,'bill_id',p_bill,'hours',v_hours,'amount',v_hours*v_hourly,'overstay_fine_id',v_fine,'overstay_fine_amount',v_fine_amount));
  COMMIT;
END$$

DELIMITER ;
CREATE OR REPLACE VIEW v_fine_balance AS
SELECT f.*, s.location_id, s.vehicle_id,
       COALESCE(w.waived,0) AS waived_amount, COALESCE(p.paid,0) AS paid_amount,
       f.amount-COALESCE(w.waived,0)-COALESCE(p.paid,0) AS outstanding_amount
FROM fine f JOIN parking_session s ON s.session_id=f.session_id
LEFT JOIN (SELECT fine_id,SUM(approved_amount) waived FROM waiver_request
           WHERE status='APPROVED' GROUP BY fine_id) w ON w.fine_id=f.fine_id
LEFT JOIN (SELECT fine_id,SUM(amount) paid FROM payment
           WHERE fine_id IS NOT NULL GROUP BY fine_id) p ON p.fine_id=f.fine_id;
-- Dropping a routine drops its routine-specific grants. Restore both runtime grants.
GRANT EXECUTE ON PROCEDURE vpms.sp_check_in TO 'vpms_runtime';
GRANT EXECUTE ON PROCEDURE vpms.sp_check_out TO 'vpms_runtime';
INSERT IGNORE INTO schema_version(version) VALUES ('1.1.0');
SELECT 'Overstay policy installed: 12 hours, INR 50 per started extra hour' AS result;
