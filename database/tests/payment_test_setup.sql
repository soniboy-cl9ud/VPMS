-- Mutating fixture: only the dedicated networking-disabled test instance may run this.
USE vpms;
DELIMITER $$
CREATE PROCEDURE sp_payment_test_setup()
BEGIN
  IF @@port<>0 OR @@skip_networking<>1 OR
     (SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Refusing payment fixtures outside isolated test instance';
  END IF;
  INSERT INTO parking_slot(slot_id,location_id,category_id,slot_code) VALUES
    (9100,1,2,'PAY-0'),(9101,1,2,'PAY-1'),(9102,1,2,'PAY-2'),(9103,1,2,'PAY-3');
  INSERT INTO app_user(user_id,username,display_name,role,is_active) VALUES
    (999,'inactive.test.admin','Inactive test administrator','ADMIN',FALSE);
END$$
CALL sp_payment_test_setup()$$
DROP PROCEDURE sp_payment_test_setup$$
DELIMITER ;
