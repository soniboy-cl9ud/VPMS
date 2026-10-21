-- Owner-only fixtures for the isolated server. Never source into the normal database.
USE vpms;
DELIMITER $$
CREATE PROCEDURE sp_fine_test_setup()
BEGIN
  IF @@port<>0 OR @@skip_networking<>1 OR
     (SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')<>1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Refusing fine fixtures outside isolated test instance';
  END IF;
  INSERT INTO app_user(user_id,username,display_name,role) VALUES
    (4,'second.campus.test','Second campus test employee','EMPLOYEE'),
    (1000,'promoted.test.admin','Promoted requester test administrator','ADMIN');
  INSERT INTO user_location(user_id,location_id) VALUES(4,1);
  INSERT INTO fine(session_id,amount,reason,issued_by) VALUES(1,200,'Synthetic promoted-requester fixture',2);
  INSERT INTO waiver_request(waiver_id,fine_id,requested_amount,request_reason,requested_by)
    VALUES(1000,LAST_INSERT_ID(),100,'Synthetic request submitted before promotion',1000);
END$$
CALL sp_fine_test_setup()$$
DROP PROCEDURE sp_fine_test_setup$$
DELIMITER ;
