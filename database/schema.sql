-- VPMS v1.0 | MySQL 8.4 LTS (also requires >= 8.0.16).
-- Fresh installation only. Does not drop or replace any existing objects.
-- Run with mysql/Workbench as the schema owner; DELIMITER is a client command.
CREATE DATABASE IF NOT EXISTS vpms CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE vpms;
SET time_zone = '+00:00';
SET SESSION sql_mode = 'STRICT_TRANS_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';

CREATE TABLE schema_version (
  version VARCHAR(20) PRIMARY KEY,
  installed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB;
INSERT INTO schema_version(version) VALUES ('1.0.0');

CREATE TABLE parking_location (
  location_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  code VARCHAR(20) NOT NULL UNIQUE,
  name VARCHAR(100) NOT NULL,
  address VARCHAR(255) NOT NULL,
  time_zone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  CHECK (is_active IN (0,1))
) ENGINE=InnoDB;

CREATE TABLE app_user (
  user_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(50) NOT NULL UNIQUE,
  display_name VARCHAR(100) NOT NULL,
  password_hash VARCHAR(255) NULL COMMENT 'Encoded Argon2id/bcrypt hash; NULL disables login',
  role ENUM('ADMIN','EMPLOYEE') NOT NULL,
  is_active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  CHECK (is_active IN (0,1))
) ENGINE=InnoDB;

CREATE TABLE user_location (
  user_id BIGINT UNSIGNED NOT NULL,
  location_id BIGINT UNSIGNED NOT NULL,
  PRIMARY KEY(user_id,location_id),
  FOREIGN KEY(user_id) REFERENCES app_user(user_id),
  FOREIGN KEY(location_id) REFERENCES parking_location(location_id)
) ENGINE=InnoDB;

CREATE TABLE vehicle_category (
  category_id SMALLINT UNSIGNED PRIMARY KEY,
  code VARCHAR(30) NOT NULL UNIQUE,
  name VARCHAR(60) NOT NULL
) ENGINE=InnoDB;

CREATE TABLE vehicle (
  vehicle_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  registration_number VARCHAR(20) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
  category_id SMALLINT UNSIGNED NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(category_id) REFERENCES vehicle_category(category_id),
  CHECK (registration_number REGEXP '^[A-Z0-9]{4,20}$')
) ENGINE=InnoDB;

CREATE TABLE parking_slot (
  slot_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  location_id BIGINT UNSIGNED NOT NULL,
  category_id SMALLINT UNSIGNED NOT NULL,
  slot_code VARCHAR(20) NOT NULL,
  is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  UNIQUE(location_id,slot_code),
  UNIQUE(slot_id,location_id,category_id),
  FOREIGN KEY(location_id) REFERENCES parking_location(location_id),
  FOREIGN KEY(category_id) REFERENCES vehicle_category(category_id),
  CHECK (is_enabled IN (0,1))
) ENGINE=InnoDB;

CREATE TABLE parking_rate (
  rate_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  location_id BIGINT UNSIGNED NOT NULL,
  category_id SMALLINT UNSIGNED NOT NULL,
  effective_from DATETIME(6) NOT NULL,
  hourly_rate DECIMAL(10,2) NOT NULL,
  UNIQUE(location_id,category_id,effective_from),
  UNIQUE(rate_id,location_id,category_id),
  FOREIGN KEY(location_id) REFERENCES parking_location(location_id),
  FOREIGN KEY(category_id) REFERENCES vehicle_category(category_id),
  CHECK (hourly_rate > 0)
) ENGINE=InnoDB;

CREATE TABLE parking_session (
  session_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  vehicle_id BIGINT UNSIGNED NOT NULL,
  location_id BIGINT UNSIGNED NOT NULL,
  category_id SMALLINT UNSIGNED NOT NULL COMMENT 'Category at entry',
  slot_id BIGINT UNSIGNED NOT NULL,
  rate_id BIGINT UNSIGNED NOT NULL,
  hourly_rate DECIMAL(10,2) NOT NULL COMMENT 'Immutable rate snapshot',
  entry_at DATETIME(6) NOT NULL COMMENT 'UTC',
  exit_at DATETIME(6) NULL COMMENT 'UTC; NULL means occupied',
  entered_by BIGINT UNSIGNED NOT NULL,
  exited_by BIGINT UNSIGNED NULL,
  active_vehicle_id BIGINT UNSIGNED GENERATED ALWAYS AS
    (CASE WHEN exit_at IS NULL THEN vehicle_id ELSE NULL END) STORED,
  active_slot_id BIGINT UNSIGNED GENERATED ALWAYS AS
    (CASE WHEN exit_at IS NULL THEN slot_id ELSE NULL END) STORED,
  UNIQUE(active_vehicle_id),
  UNIQUE(active_slot_id),
  FOREIGN KEY(vehicle_id) REFERENCES vehicle(vehicle_id),
  FOREIGN KEY(slot_id,location_id,category_id)
    REFERENCES parking_slot(slot_id,location_id,category_id),
  FOREIGN KEY(rate_id,location_id,category_id)
    REFERENCES parking_rate(rate_id,location_id,category_id),
  FOREIGN KEY(entered_by) REFERENCES app_user(user_id),
  FOREIGN KEY(exited_by) REFERENCES app_user(user_id),
  INDEX ix_session_vehicle_time(vehicle_id,entry_at),
  INDEX ix_session_location_time(location_id,entry_at),
  INDEX ix_session_slot_time(slot_id,entry_at),
  CHECK (hourly_rate > 0),
  CHECK ((exit_at IS NULL AND exited_by IS NULL) OR
         (exit_at IS NOT NULL AND exited_by IS NOT NULL AND exit_at >= entry_at))
) ENGINE=InnoDB;

CREATE TABLE parking_bill (
  bill_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  session_id BIGINT UNSIGNED NOT NULL UNIQUE,
  billed_hours INT UNSIGNED NOT NULL,
  amount DECIMAL(12,2) NOT NULL,
  issued_at DATETIME(6) NOT NULL,
  FOREIGN KEY(session_id) REFERENCES parking_session(session_id),
  CHECK (billed_hours >= 1),
  CHECK (amount > 0)
) ENGINE=InnoDB;

CREATE TABLE fine (
  fine_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  session_id BIGINT UNSIGNED NOT NULL,
  reason VARCHAR(255) NOT NULL,
  amount DECIMAL(12,2) NOT NULL,
  issued_by BIGINT UNSIGNED NOT NULL,
  issued_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(session_id) REFERENCES parking_session(session_id),
  FOREIGN KEY(issued_by) REFERENCES app_user(user_id),
  INDEX ix_fine_session(session_id),
  CHECK (amount > 0),
  CHECK (CHAR_LENGTH(TRIM(reason)) > 0)
) ENGINE=InnoDB;

CREATE TABLE waiver_request (
  waiver_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  fine_id BIGINT UNSIGNED NOT NULL,
  requested_amount DECIMAL(12,2) NOT NULL,
  request_reason VARCHAR(255) NOT NULL,
  requested_by BIGINT UNSIGNED NOT NULL,
  requested_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  status ENUM('PENDING','APPROVED','REJECTED') NOT NULL DEFAULT 'PENDING',
  approved_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
  decided_by BIGINT UNSIGNED NULL,
  decided_at DATETIME(6) NULL,
  decision_reason VARCHAR(255) NULL,
  pending_fine_id BIGINT UNSIGNED GENERATED ALWAYS AS
    (CASE WHEN status='PENDING' THEN fine_id ELSE NULL END) STORED,
  UNIQUE(pending_fine_id),
  FOREIGN KEY(fine_id) REFERENCES fine(fine_id),
  FOREIGN KEY(requested_by) REFERENCES app_user(user_id),
  FOREIGN KEY(decided_by) REFERENCES app_user(user_id),
  CHECK (requested_amount > 0),
  CHECK (CHAR_LENGTH(TRIM(request_reason)) > 0),
  CHECK ((status='PENDING' AND approved_amount=0 AND decided_by IS NULL
          AND decided_at IS NULL AND decision_reason IS NULL) OR
         (status IN ('APPROVED','REJECTED') AND decided_by IS NOT NULL
          AND decided_by<>requested_by AND decided_at IS NOT NULL
          AND decided_at>=requested_at AND decision_reason IS NOT NULL
          AND CHAR_LENGTH(TRIM(decision_reason))>0
          AND ((status='APPROVED' AND approved_amount>0 AND approved_amount<=requested_amount)
            OR (status='REJECTED' AND approved_amount=0))))
) ENGINE=InnoDB;

CREATE TABLE payment (
  payment_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  bill_id BIGINT UNSIGNED NULL,
  fine_id BIGINT UNSIGNED NULL,
  amount DECIMAL(12,2) NOT NULL,
  method ENUM('CASH','UPI','CARD') NOT NULL,
  external_reference VARCHAR(100) NULL COMMENT 'Manual receipt/reference only; no gateway',
  request_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
  collected_by BIGINT UNSIGNED NOT NULL,
  paid_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(bill_id) REFERENCES parking_bill(bill_id),
  FOREIGN KEY(fine_id) REFERENCES fine(fine_id),
  FOREIGN KEY(collected_by) REFERENCES app_user(user_id),
  INDEX ix_payment_time(paid_at),
  CHECK ((bill_id IS NOT NULL AND fine_id IS NULL) OR
         (bill_id IS NULL AND fine_id IS NOT NULL)),
  CHECK (amount > 0),
  CHECK (CHAR_LENGTH(TRIM(request_key)) > 0),
  CHECK (method='CASH' OR (external_reference IS NOT NULL
         AND CHAR_LENGTH(TRIM(external_reference))>0))
) ENGINE=InnoDB;

CREATE TABLE audit_log (
  audit_id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  actor_id BIGINT UNSIGNED NOT NULL,
  location_id BIGINT UNSIGNED NULL,
  action VARCHAR(40) NOT NULL,
  entity_type VARCHAR(40) NOT NULL,
  entity_id BIGINT UNSIGNED NOT NULL,
  details JSON NOT NULL,
  occurred_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY(actor_id) REFERENCES app_user(user_id),
  FOREIGN KEY(location_id) REFERENCES parking_location(location_id),
  INDEX ix_audit_time(occurred_at),
  INDEX ix_audit_entity(entity_type,entity_id)
) ENGINE=InnoDB;

-- Aggregate each child separately: joins cannot multiply payments/waivers.
CREATE VIEW v_bill_balance AS
SELECT b.*, s.location_id, s.vehicle_id,
       COALESCE(p.paid,0) AS paid_amount,
       b.amount-COALESCE(p.paid,0) AS outstanding_amount
FROM parking_bill b JOIN parking_session s ON s.session_id=b.session_id
LEFT JOIN (SELECT bill_id,SUM(amount) paid FROM payment
           WHERE bill_id IS NOT NULL GROUP BY bill_id) p ON p.bill_id=b.bill_id;

CREATE VIEW v_fine_balance AS
SELECT f.*, s.location_id, s.vehicle_id,
       COALESCE(w.waived,0) AS waived_amount, COALESCE(p.paid,0) AS paid_amount,
       f.amount-COALESCE(w.waived,0)-COALESCE(p.paid,0) AS outstanding_amount
FROM fine f JOIN parking_session s ON s.session_id=f.session_id
LEFT JOIN (SELECT fine_id,SUM(approved_amount) waived FROM waiver_request
           WHERE status='APPROVED' GROUP BY fine_id) w ON w.fine_id=f.fine_id
LEFT JOIN (SELECT fine_id,SUM(amount) paid FROM payment
           WHERE fine_id IS NOT NULL GROUP BY fine_id) p ON p.fine_id=f.fine_id;

CREATE VIEW v_payment_receipt AS
SELECT p.*, COALESCE(bs.location_id,fs.location_id) AS location_id,
       COALESCE(bs.vehicle_id,fs.vehicle_id) AS vehicle_id,
       CASE WHEN p.bill_id IS NOT NULL THEN 'PARKING' ELSE 'FINE' END AS purpose
FROM payment p
LEFT JOIN parking_bill b ON b.bill_id=p.bill_id
LEFT JOIN parking_session bs ON bs.session_id=b.session_id
LEFT JOIN fine f ON f.fine_id=p.fine_id
LEFT JOIN parking_session fs ON fs.session_id=f.session_id;

CREATE VIEW v_slot_availability AS
SELECT sl.*, CASE WHEN s.session_id IS NOT NULL THEN 'OCCUPIED'
                  WHEN sl.is_enabled=0 OR l.is_active=0 THEN 'DISABLED'
                  ELSE 'AVAILABLE' END AS availability,
       s.session_id
FROM parking_slot sl JOIN parking_location l ON l.location_id=sl.location_id
LEFT JOIN parking_session s ON s.active_slot_id=sl.slot_id;

DELIMITER $$
-- Private helper. No EXECUTE grant to the application for this routine.
CREATE PROCEDURE sp_assert_access(IN p_actor BIGINT UNSIGNED,
  IN p_location BIGINT UNSIGNED, IN p_admin_only BOOLEAN)
SQL SECURITY DEFINER
BEGIN
  IF NOT EXISTS (SELECT 1 FROM app_user u WHERE u.user_id=p_actor AND u.is_active=1
      AND (u.role='ADMIN' OR (p_admin_only=0 AND EXISTS
          (SELECT 1 FROM user_location ul WHERE ul.user_id=p_actor
           AND ul.location_id=p_location)))) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Inactive user or access denied';
  END IF;
END$$

-- Procedures own their transactions. JDBC must CALL with autocommit=true.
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
  SELECT sl.is_enabled INTO v_enabled FROM parking_slot sl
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
    hourly_rate,entry_at,entered_by)
    VALUES(v_vehicle,p_location,p_category,p_slot,v_rate,v_hourly,p_entry,p_actor);
  SET p_session=LAST_INSERT_ID();
  INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
    VALUES(p_actor,p_location,'CHECK_IN','SESSION',p_session,
           JSON_OBJECT('plate',v_plate,'slot_id',p_slot,'entry_at',p_entry));
  COMMIT;
END$$

CREATE PROCEDURE sp_check_out(IN p_actor BIGINT UNSIGNED, IN p_session BIGINT UNSIGNED,
  IN p_exit DATETIME(6), OUT p_bill BIGINT UNSIGNED)
SQL SECURITY DEFINER
BEGIN
  DECLARE v_location BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_entry DATETIME(6);
  DECLARE v_exit DATETIME(6);
  DECLARE v_hourly DECIMAL(10,2);
  DECLARE v_hours INT UNSIGNED;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET p_bill=NULL;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  SELECT location_id,entry_at,exit_at,hourly_rate INTO v_location,v_entry,v_exit,v_hourly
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
  INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
    VALUES(p_actor,v_location,'CHECK_OUT','SESSION',p_session,
           JSON_OBJECT('exit_at',p_exit,'bill_id',p_bill,'hours',v_hours,'amount',v_hours*v_hourly));
  COMMIT;
END$$

CREATE PROCEDURE sp_issue_fine(IN p_actor BIGINT UNSIGNED, IN p_session BIGINT UNSIGNED,
  IN p_amount DECIMAL(12,2), IN p_reason VARCHAR(255), OUT p_fine BIGINT UNSIGNED)
SQL SECURITY DEFINER
BEGIN
  DECLARE v_location BIGINT UNSIGNED DEFAULT NULL;
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET p_fine=NULL;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  SELECT location_id INTO v_location FROM parking_session WHERE session_id=p_session FOR UPDATE;
  CALL sp_assert_access(p_actor,v_location,0);
  IF v_location IS NULL OR p_amount IS NULL OR p_amount<=0 OR p_reason IS NULL
     OR CHAR_LENGTH(TRIM(p_reason))=0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid fine';
  END IF;
  INSERT INTO fine(session_id,amount,reason,issued_by) VALUES(p_session,p_amount,p_reason,p_actor);
  SET p_fine=LAST_INSERT_ID();
  INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
    VALUES(p_actor,v_location,'ISSUE_FINE','FINE',p_fine,JSON_OBJECT('amount',p_amount,'reason',p_reason));
  COMMIT;
END$$

CREATE PROCEDURE sp_request_waiver(IN p_actor BIGINT UNSIGNED, IN p_fine BIGINT UNSIGNED,
  IN p_amount DECIMAL(12,2), IN p_reason VARCHAR(255), OUT p_waiver BIGINT UNSIGNED)
SQL SECURITY DEFINER
BEGIN
  DECLARE v_location BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_lock BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_due DECIMAL(12,2);
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET p_waiver=NULL;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  SELECT fine_id INTO v_lock FROM fine WHERE fine_id=p_fine FOR UPDATE;
  SELECT location_id,outstanding_amount INTO v_location,v_due FROM v_fine_balance WHERE fine_id=p_fine;
  CALL sp_assert_access(p_actor,v_location,0);
  IF NOT EXISTS(SELECT 1 FROM app_user WHERE user_id=p_actor AND role='EMPLOYEE') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Only employees submit waiver requests';
  END IF;
  IF v_lock IS NULL OR p_amount IS NULL OR p_amount<=0 OR p_amount>v_due
     OR p_reason IS NULL OR CHAR_LENGTH(TRIM(p_reason))=0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid waiver amount or reason';
  END IF;
  INSERT INTO waiver_request(fine_id,requested_amount,request_reason,requested_by)
    VALUES(p_fine,p_amount,p_reason,p_actor);
  SET p_waiver=LAST_INSERT_ID();
  INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
    VALUES(p_actor,v_location,'REQUEST_WAIVER','WAIVER',p_waiver,
           JSON_OBJECT('fine_id',p_fine,'amount',p_amount,'reason',p_reason));
  COMMIT;
END$$

CREATE PROCEDURE sp_decide_waiver(IN p_actor BIGINT UNSIGNED, IN p_waiver BIGINT UNSIGNED,
  IN p_approve BOOLEAN, IN p_amount DECIMAL(12,2), IN p_reason VARCHAR(255))
SQL SECURITY DEFINER
BEGIN
  DECLARE v_fine BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_lock BIGINT UNSIGNED;
  DECLARE v_location BIGINT UNSIGNED;
  DECLARE v_due DECIMAL(12,2);
  DECLARE v_requested DECIMAL(12,2);
  DECLARE v_requester BIGINT UNSIGNED;
  DECLARE v_status VARCHAR(10);
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  -- Read routing key first; all fine money operations lock the fine before a request.
  SELECT fine_id INTO v_fine FROM waiver_request WHERE waiver_id=p_waiver;
  IF v_fine IS NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Waiver request not found';
  END IF;
  SELECT fine_id INTO v_lock FROM fine WHERE fine_id=v_fine FOR UPDATE;
  SELECT requested_amount,requested_by,status INTO v_requested,v_requester,v_status
    FROM waiver_request WHERE waiver_id=p_waiver FOR UPDATE;
  SELECT location_id,outstanding_amount INTO v_location,v_due FROM v_fine_balance WHERE fine_id=v_fine;
  CALL sp_assert_access(p_actor,v_location,1);
  IF v_status<>'PENDING' OR v_requester=p_actor OR p_approve IS NULL OR p_approve NOT IN(0,1)
     OR p_amount IS NULL OR p_reason IS NULL OR CHAR_LENGTH(TRIM(p_reason))=0
     OR (p_approve=1 AND (p_amount<=0 OR p_amount>v_requested OR p_amount>v_due))
     OR (p_approve=0 AND p_amount<>0) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid decision or amount exceeds remaining fine';
  END IF;
  UPDATE waiver_request SET status=IF(p_approve=1,'APPROVED','REJECTED'),
    approved_amount=p_amount,decided_by=p_actor,decided_at=UTC_TIMESTAMP(6),decision_reason=p_reason
    WHERE waiver_id=p_waiver;
  INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
    VALUES(p_actor,v_location,'DECIDE_WAIVER','WAIVER',p_waiver,
           JSON_OBJECT('approved',p_approve,'amount',p_amount,'reason',p_reason));
  COMMIT;
END$$

CREATE PROCEDURE sp_record_payment(IN p_actor BIGINT UNSIGNED, IN p_bill BIGINT UNSIGNED,
  IN p_fine BIGINT UNSIGNED, IN p_amount DECIMAL(12,2), IN p_method VARCHAR(10),
  IN p_reference VARCHAR(100), IN p_key VARCHAR(64), OUT p_payment BIGINT UNSIGNED)
SQL SECURITY DEFINER
BEGIN
  DECLARE v_lock BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_location BIGINT UNSIGNED DEFAULT NULL;
  DECLARE v_due DECIMAL(12,2);
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  SET p_payment=NULL;
  SET TRANSACTION ISOLATION LEVEL READ COMMITTED;
  START TRANSACTION;
  IF (p_bill IS NULL)=(p_fine IS NULL) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Payment needs exactly one bill or fine';
  END IF;
  IF p_bill IS NOT NULL THEN
    SELECT bill_id INTO v_lock FROM parking_bill WHERE bill_id=p_bill FOR UPDATE;
    SELECT location_id,outstanding_amount INTO v_location,v_due FROM v_bill_balance WHERE bill_id=p_bill;
  ELSE
    SELECT fine_id INTO v_lock FROM fine WHERE fine_id=p_fine FOR UPDATE;
    SELECT location_id,outstanding_amount INTO v_location,v_due FROM v_fine_balance WHERE fine_id=p_fine;
  END IF;
  CALL sp_assert_access(p_actor,v_location,0);
  -- Same key + same payload is a safe JDBC retry; a changed payload is an error.
  IF EXISTS(SELECT 1 FROM payment WHERE request_key=p_key) THEN
    IF NOT EXISTS(SELECT 1 FROM payment WHERE request_key=p_key
      AND bill_id <=> p_bill AND fine_id <=> p_fine AND amount=p_amount
      AND method=p_method AND external_reference <=> p_reference AND collected_by=p_actor) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Payment request key reused with different payload';
    END IF;
    SELECT payment_id INTO p_payment FROM payment WHERE request_key=p_key;
  ELSE
    IF v_lock IS NULL OR p_amount IS NULL OR p_amount<=0 OR p_amount>v_due
       OR p_method IS NULL OR p_method NOT IN('CASH','UPI','CARD')
       OR p_key IS NULL OR CHAR_LENGTH(TRIM(p_key))=0
       OR (p_method<>'CASH' AND (p_reference IS NULL OR CHAR_LENGTH(TRIM(p_reference))=0)) THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid payment or amount exceeds balance';
    END IF;
    INSERT INTO payment(bill_id,fine_id,amount,method,external_reference,request_key,collected_by)
      VALUES(p_bill,p_fine,p_amount,p_method,p_reference,p_key,p_actor);
    SET p_payment=LAST_INSERT_ID();
    INSERT INTO audit_log(actor_id,location_id,action,entity_type,entity_id,details)
      VALUES(p_actor,v_location,'RECORD_PAYMENT','PAYMENT',p_payment,
             JSON_OBJECT('bill_id',p_bill,'fine_id',p_fine,'amount',p_amount,'method',p_method));
  END IF;
  COMMIT;
END$$
DELIMITER ;
