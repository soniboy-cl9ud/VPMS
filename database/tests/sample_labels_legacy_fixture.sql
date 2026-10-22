-- Owner-only test fixture. Converts six tracked fictional samples to their old labels.
USE vpms;
DELIMITER $$
CREATE PROCEDURE sp_sample_labels_fixture()
BEGIN
  IF @@port<>0 OR @@skip_networking<>1 OR
     (SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Refusing sample label fixture outside isolated instance';
  END IF;
  CREATE TABLE sample_label_test_guard (
    vehicle_id BIGINT UNSIGNED PRIMARY KEY,new_plate VARCHAR(20),old_plate VARCHAR(20)
  );
  INSERT INTO sample_label_test_guard
    SELECT vehicle_id,registration_number,CASE registration_number WHEN 'DL08SA4101' THEN 'DEMO1B01'
      WHEN 'DL03CT7301' THEN 'DEMOHISTORY01' WHEN 'UP16BA7401' THEN 'DEMOPART1'
      WHEN 'DL01CA5101' THEN 'DEMO1C01' WHEN 'DL02CB5206' THEN 'DEMO2C06' ELSE 'DEMO2H02' END
    FROM vehicle WHERE registration_number IN ('DL08SA4101','DL03CT7301','UP16BA7401','DL01CA5101','DL02CB5206','HR55HB6202');
  IF (SELECT COUNT(*) FROM sample_label_test_guard)<>6 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Missing final sample fixtures'; END IF;
  SET @sample_sessions=(SELECT COUNT(*) FROM parking_session);
  SET @sample_bills=(SELECT SUM(amount) FROM parking_bill);
  SET @sample_payments=(SELECT SUM(amount) FROM payment);
  SET @sample_fines=(SELECT SUM(amount) FROM fine);
  SET @sample_waivers=(SELECT SUM(approved_amount) FROM waiver_request);
  UPDATE vehicle v JOIN sample_label_test_guard g ON g.vehicle_id=v.vehicle_id SET v.registration_number=g.old_plate;
  UPDATE vpms_demo_case c JOIN parking_session s ON s.session_id=c.session_id
    JOIN sample_label_test_guard g ON g.vehicle_id=s.vehicle_id SET c.plate=g.old_plate;
END$$
CALL sp_sample_labels_fixture()$$
DROP PROCEDURE sp_sample_labels_fixture$$
DELIMITER ;
