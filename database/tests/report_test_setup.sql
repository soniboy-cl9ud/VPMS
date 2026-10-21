-- OWNER ONLY: deterministic financial and IST-midnight fixtures, isolated server only.
USE vpms;
DELIMITER $$
CREATE PROCEDURE sp_report_test_setup()
BEGIN
  IF @@port<>0 OR @@skip_networking<>1 OR
     (SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Refusing report fixtures outside isolated test instance';
  END IF;
  INSERT INTO parking_location(location_id,code,name,address) VALUES
    (9800,'REPORT-A','Report fixture A','Synthetic'),(9801,'REPORT-B','Report fixture B','Synthetic');
  INSERT INTO parking_slot(slot_id,location_id,category_id,slot_code,is_enabled) VALUES
    (98000,9800,1,'B-01',1),(98001,9800,1,'B-02',1),(98002,9800,1,'B-03',1),(98003,9800,1,'B-04',0),
    (98004,9801,1,'B-01',1);
  INSERT INTO parking_rate(rate_id,location_id,category_id,effective_from,hourly_rate) VALUES
    (9800,9800,1,'2026-01-01',20),(9801,9801,1,'2026-01-01',20);
  INSERT INTO vehicle(vehicle_id,registration_number,category_id) VALUES
    (98000,'REPORTTEST01',1),(98001,'REPORTTEST02',1),(98002,'REPORTTEST03',1),(98003,'REPORTTEST04',1);
  INSERT INTO parking_session(session_id,vehicle_id,location_id,category_id,slot_id,rate_id,hourly_rate,
      entry_at,exit_at,entered_by,exited_by,maximum_stay_hours,overstay_interval_minutes,overstay_fine_per_interval) VALUES
    (98000,98000,9800,1,98000,9800,20,'2026-10-16 18:29:59.999999','2026-10-17 18:30:00',1,1,12,60,50),
    (98001,98001,9800,1,98001,9800,20,'2026-10-17 18:29:59.999999',NULL,1,NULL,12,60,50),
    (98002,98002,9800,1,98002,9800,20,'2026-10-17 18:30:00','2026-10-17 19:00:00',1,1,12,60,50),
    (98003,98003,9801,1,98004,9801,20,'2026-10-17 05:30:00','2026-10-17 06:30:00',1,1,12,60,50);
  INSERT INTO parking_bill(bill_id,session_id,billed_hours,amount,issued_at) VALUES
    (98000,98000,5,100,'2026-10-17 18:29:59.999999'),
    (98001,98002,10,200,'2026-10-17 18:30:00'),(98002,98003,4,80,'2026-10-17 06:30:00');
  INSERT INTO fine(fine_id,session_id,reason,amount,issued_by,issued_at) VALUES
    (98000,98000,'Synthetic report fine',150,1,'2026-10-17 07:00:00'),
    (98001,98002,'Synthetic pending fine',300,1,'2026-10-18 07:00:00');
  INSERT INTO payment(bill_id,fine_id,amount,method,external_reference,request_key,collected_by,paid_at) VALUES
    (98000,NULL,40,'CASH',NULL,'report-bill-a-1',1,'2026-10-17 08:00:00'),
    (98000,NULL,60,'UPI','REPORT-UPI','report-bill-a-2',1,'2026-10-17 18:30:00'),
    (98001,NULL,50,'CASH',NULL,'report-bill-b-1',1,'2026-10-18 08:00:00'),
    (NULL,98000,30,'CARD','REPORT-CARD-1','report-fine-a-1',1,'2026-10-17 08:00:00'),
    (NULL,98000,20,'CARD','REPORT-CARD-2','report-fine-a-2',1,'2026-10-18 08:00:00'),
    (98002,NULL,80,'CASH',NULL,'report-other-site',1,'2026-10-17 08:00:00');
  INSERT INTO waiver_request(fine_id,requested_amount,request_reason,requested_by,requested_at,status,
      approved_amount,decided_by,decided_at,decision_reason) VALUES
    (98000,70,'Synthetic report request',2,'2026-10-17 09:00:00','APPROVED',50,1,'2026-10-17 19:30:00','Synthetic approval');
  INSERT INTO waiver_request(fine_id,requested_amount,request_reason,requested_by,requested_at) VALUES
    (98001,100,'Synthetic pending request',2,'2026-10-18 09:00:00');
END$$
CALL sp_report_test_setup()$$
DROP PROCEDURE sp_report_test_setup$$
DELIMITER ;
