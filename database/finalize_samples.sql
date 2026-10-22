-- Final presentation labels for the existing synthetic sample vehicles.
-- Close VPMS and run as schema owner. No visits, charges, payments or audit history are deleted.
-- Applies only to vehicles linked to the tracked expanded sample cases, never arbitrary user vehicles.
USE vpms;
SET time_zone='+00:00';
DELIMITER $$
DROP PROCEDURE IF EXISTS sp_finalize_sample_labels$$
CREATE PROCEDURE sp_finalize_sample_labels()
main: BEGIN
  DECLARE v_site INT DEFAULT 1;
  DECLARE v_kind INT;
  DECLARE v_i INT;
  DECLARE v_limit INT;
  DECLARE v_actor BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_count INT DEFAULT 0;
  DECLARE v_old VARCHAR(20);
  DECLARE v_new VARCHAR(20);
  DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN ROLLBACK;DROP TEMPORARY TABLE IF EXISTS vpms_sample_rename;RESIGNAL;END;
  IF NOT EXISTS(SELECT 1 FROM schema_version WHERE version='1.2.0') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Install schema 1.2.0 before final sample labels';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema='vpms' AND table_name='vpms_demo_case') THEN
    SELECT 'No expanded sample dataset found; existing vehicles were left unchanged' AS result;
    LEAVE main;
  END IF;
  DROP TEMPORARY TABLE IF EXISTS vpms_sample_rename;
  CREATE TEMPORARY TABLE vpms_sample_rename (
    old_plate VARCHAR(20) PRIMARY KEY,new_plate VARCHAR(20) NOT NULL UNIQUE,vehicle_id BIGINT UNSIGNED NULL UNIQUE
  ) ENGINE=InnoDB;
  WHILE v_site<=2 DO
    SET v_kind=1;
    WHILE v_kind<=3 DO
      SET v_limit=ELT(v_kind,12,6,2);SET v_i=1;
      WHILE v_i<=v_limit DO
        SET v_old=CONCAT('DEMO',v_site,ELT(v_kind,'B','C','H'),LPAD(v_i,2,'0'));
        SET v_new=CONCAT(CASE
          WHEN v_site=1 AND v_kind=1 THEN 'DL08SA'
          WHEN v_site=2 AND v_kind=1 THEN 'DL09SB'
          WHEN v_site=1 AND v_kind=2 THEN 'DL01CA'
          WHEN v_site=2 AND v_kind=2 THEN 'DL02CB'
          WHEN v_site=1 THEN 'HR38HA' ELSE 'HR55HB' END,
          ELT(v_kind,4000,5000,6000)+v_site*100+v_i);
        INSERT INTO vpms_sample_rename(old_plate,new_plate) VALUES(v_old,v_new);
        SET v_i=v_i+1;
      END WHILE;
      SET v_kind=v_kind+1;
    END WHILE;
    SET v_site=v_site+1;
  END WHILE;
  INSERT INTO vpms_sample_rename(old_plate,new_plate) VALUES
    ('DEMOHISTORY01','DL03CT7301'),('DEMOPART1','UP16BA7401'),('DEMOPART2','HR26BB7402');
  START TRANSACTION;
  UPDATE vpms_sample_rename m JOIN vehicle v ON v.registration_number=m.old_plate
    SET m.vehicle_id=v.vehicle_id
    WHERE EXISTS(SELECT 1 FROM vpms_demo_case c JOIN parking_session s ON s.session_id=c.session_id
      WHERE s.vehicle_id=v.vehicle_id AND c.plate=m.old_plate);
  -- A collision stops the ENTIRE rename. No merging and no replacement of another vehicle.
  IF EXISTS(SELECT 1 FROM vpms_sample_rename m JOIN vehicle v ON v.registration_number=m.new_plate
      WHERE m.vehicle_id IS NOT NULL AND v.vehicle_id<>m.vehicle_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='A sample registration already exists; no labels changed';
  END IF;
  SELECT user_id INTO v_actor FROM app_user WHERE username='_vpms_demo_admin' AND is_active=1 AND role='ADMIN';
  SELECT COUNT(*) INTO v_count FROM vpms_sample_rename WHERE vehicle_id IS NOT NULL;
  IF v_count>0 AND v_actor IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Sample setup actor missing; no labels changed';
  END IF;
  UPDATE vehicle v JOIN vpms_sample_rename m ON m.vehicle_id=v.vehicle_id
    SET v.registration_number=m.new_plate;
  UPDATE vpms_demo_case c JOIN parking_session s ON s.session_id=c.session_id
    JOIN vpms_sample_rename m ON m.vehicle_id=s.vehicle_id AND c.plate=m.old_plate
    SET c.plate=m.new_plate;
  INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
    SELECT v_actor,NULL,'RENAME_SAMPLE_VEHICLE','VEHICLE',vehicle_id,
      JSON_OBJECT('old_plate',old_plate,'new_plate',new_plate,'reason','Final fictional sample registration')
    FROM vpms_sample_rename WHERE vehicle_id IS NOT NULL;
  -- Only the original synthetic display labels are updated; passwords/roles remain untouched.
  UPDATE app_user SET display_name=CASE username
      WHEN '_vpms_demo_admin' THEN 'Karan Mehta'
      WHEN '_vpms_demo_campus' THEN 'Arjun Singh' ELSE 'Meera Kapoor' END
    WHERE username IN ('_vpms_demo_admin','_vpms_demo_campus','_vpms_demo_market')
      AND display_name IN ('DEMO setup administrator','DEMO campus attendant','DEMO market attendant');
  COMMIT;
  DROP TEMPORARY TABLE vpms_sample_rename;
  SELECT 'Final sample labels ready' AS result,v_count AS vehicles_renamed;
END$$
CALL sp_finalize_sample_labels()$$
DROP PROCEDURE sp_finalize_sample_labels$$
DELIMITER ;
