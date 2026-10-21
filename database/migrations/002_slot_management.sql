-- Additive, repeatable upgrade. Run as schema owner after 001_overstay.sql.
USE vpms;
DELIMITER $$
DROP PROCEDURE IF EXISTS vpms_require_slot_upgrade$$
CREATE PROCEDURE vpms_require_slot_upgrade()
BEGIN
  IF NOT EXISTS(SELECT 1 FROM schema_version WHERE version='1.1.0') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Install migration 001_overstay.sql first';
  END IF;
END$$
CALL vpms_require_slot_upgrade()$$
DROP PROCEDURE vpms_require_slot_upgrade$$

DROP PROCEDURE IF EXISTS sp_add_slot$$
CREATE PROCEDURE sp_add_slot(IN p_actor BIGINT UNSIGNED, IN p_location BIGINT UNSIGNED,
  IN p_code VARCHAR(255), IN p_category VARCHAR(30), OUT p_slot BIGINT UNSIGNED)
SQL SECURITY DEFINER
BEGIN
  DECLARE v_location BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_category SMALLINT UNSIGNED DEFAULT NULL;
  DECLARE v_existing_category SMALLINT UNSIGNED DEFAULT NULL;
  DECLARE v_code VARCHAR(255);
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET p_slot=NULL;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  CALL sp_assert_access(p_actor,p_location,1);
  SET v_code=UPPER(TRIM(p_code));
  IF v_code IS NULL OR CHAR_LENGTH(v_code)>20 OR v_code NOT REGEXP '^[A-Z0-9][A-Z0-9_-]{0,19}$' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid slot code';
  END IF;
  -- Serialize additions at one site, including duplicate submissions after lost responses.
  SELECT location_id INTO v_location FROM parking_location WHERE location_id=p_location FOR UPDATE;
  IF v_location IS NULL THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Unknown location'; END IF;
  SELECT category_id INTO v_category FROM vehicle_category WHERE code=p_category;
  IF v_category IS NULL THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Unknown category'; END IF;
  SELECT slot_id,category_id INTO p_slot,v_existing_category FROM parking_slot
    WHERE location_id=p_location AND slot_code=v_code;
  IF p_slot IS NOT NULL THEN
    IF v_existing_category<>v_category THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Slot code already belongs to another category';
    END IF;
  ELSE
    INSERT INTO parking_slot(location_id,category_id,slot_code) VALUES(p_location,v_category,v_code);
    SET p_slot=LAST_INSERT_ID();
    INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
      VALUES(p_actor,p_location,'ADD_SLOT','SLOT',p_slot,JSON_OBJECT('code',v_code,'category',p_category));
  END IF;
  COMMIT;
END$$

DROP PROCEDURE IF EXISTS sp_set_slot_enabled$$
CREATE PROCEDURE sp_set_slot_enabled(IN p_actor BIGINT UNSIGNED, IN p_location BIGINT UNSIGNED,
  IN p_slot BIGINT UNSIGNED, IN p_enabled BOOLEAN)
SQL SECURITY DEFINER
BEGIN
  DECLARE v_enabled BOOLEAN DEFAULT NULL;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  CALL sp_assert_access(p_actor,p_location,1);
  IF p_enabled IS NULL OR p_enabled NOT IN (0,1) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid slot setting';
  END IF;
  -- Uses the same slot lock as check-in. Disabling never closes an active visit.
  SELECT is_enabled INTO v_enabled FROM parking_slot
    WHERE slot_id=p_slot AND location_id=p_location FOR UPDATE;
  IF v_enabled IS NULL THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Slot not found at this location'; END IF;
  IF v_enabled<>p_enabled THEN
    UPDATE parking_slot SET is_enabled=p_enabled WHERE slot_id=p_slot;
    INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
      VALUES(p_actor,p_location,'SET_SLOT_ENABLED','SLOT',p_slot,
        JSON_OBJECT('previous_enabled',v_enabled,'enabled',p_enabled));
  END IF;
  COMMIT;
END$$
DELIMITER ;
GRANT EXECUTE ON PROCEDURE vpms.sp_add_slot TO 'vpms_runtime';
GRANT EXECUTE ON PROCEDURE vpms.sp_set_slot_enabled TO 'vpms_runtime';
INSERT IGNORE INTO schema_version(version) VALUES ('1.2.0');
SELECT 'installed: slot management 1.2.0' AS result;
