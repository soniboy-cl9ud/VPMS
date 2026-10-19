-- Synthetic demo data only. Run ONCE after schema.sql in a fresh vpms database.
-- Requires current UTC date >= 2026-10-16. Operational writes use real procedures.
USE vpms;
SET time_zone = '+00:00';

INSERT INTO parking_location(location_id,code,name,address) VALUES
 (1,'CAMPUS','College Main Gate','Demo Engineering College, Sector 18, New Delhi'),
 (2,'MARKET','City Market Parking','Demo Central Market, Sector 22, New Delhi');
-- No usable passwords are shipped. Provision encoded hashes before enabling login.
INSERT INTO app_user(user_id,username,display_name,role,password_hash) VALUES
 (1,'admin','Aditi Sharma','ADMIN',NULL),
 (2,'campus.staff','Ravi Kumar','EMPLOYEE',NULL),
 (3,'market.staff','Neha Singh','EMPLOYEE',NULL);
INSERT INTO user_location VALUES (2,1),(3,2);
INSERT INTO vehicle_category VALUES
 (1,'TWO_WHEELER','Two wheeler'),
 (2,'LIGHT_FOUR_WHEELER','Light four wheeler'),
 (3,'HEAVY_FOUR_WHEELER','Heavy four wheeler');
INSERT INTO parking_slot(slot_id,location_id,category_id,slot_code,is_enabled) VALUES
 (1,1,1,'B-01',1),(2,1,2,'C-01',1),(3,1,3,'H-01',1),(4,1,2,'C-02',1),
 (5,2,1,'B-01',1),(6,2,2,'C-01',1),(7,2,3,'H-01',1),(8,2,2,'C-02',0);
INSERT INTO parking_rate(rate_id,location_id,category_id,effective_from,hourly_rate) VALUES
 (1,1,1,'2026-01-01 00:00:00',20),
 (2,1,2,'2026-01-01 00:00:00',40),
 (3,1,3,'2026-01-01 00:00:00',80),
 (4,2,1,'2026-01-01 00:00:00',25),
 (5,2,2,'2026-01-01 00:00:00',50),
 (6,2,3,'2026-01-01 00:00:00',100);

-- Repeated plate: two visits at different simulated locations.
CALL sp_check_in(2,1,'DL 01 AB 1234',2,2,'2026-10-14 03:30:00',@s1);
CALL sp_check_out(2,@s1,'2026-10-14 05:00:00',@b1); -- 2 x 40 = 80
CALL sp_record_payment(2,@b1,NULL,80,'UPI','DEMO-UPI-001','seed-pay-01',@p);
CALL sp_check_in(3,2,'DL01AB1234',2,6,'2026-10-15 04:30:00',@s2);
CALL sp_check_out(3,@s2,'2026-10-15 07:45:00',@b2); -- 4 x 50 = 200
CALL sp_record_payment(3,@b2,NULL,100,'CASH',NULL,'seed-pay-02',@p);
CALL sp_issue_fine(3,@s2,500,'Vehicle crossed the marked parking boundary',@f1);
CALL sp_request_waiver(3,@f1,300,'Faded markings; driver agreed to pay remaining penalty',@w1);
CALL sp_decide_waiver(1,@w1,1,200,'Photographs confirm faded markings; partial relief approved');
CALL sp_record_payment(3,NULL,@f1,100,'CASH',NULL,'seed-pay-03',@p);

CALL sp_check_in(2,1,'DL8SCD4567',1,1,'2026-10-15 03:00:00',@s3);
CALL sp_check_out(2,@s3,'2026-10-15 03:45:00',@b3); -- minimum 1 x 20
CALL sp_record_payment(2,@b3,NULL,20,'CASH',NULL,'seed-pay-04',@p);
CALL sp_issue_fine(2,@s3,100,'Ticket could not be presented during inspection',@f2);
CALL sp_request_waiver(2,@f2,100,'Driver subsequently produced the original valid ticket',@w2);
CALL sp_decide_waiver(1,@w2,1,100,'Ticket number verified against the entry record');

CALL sp_check_in(2,1,'HR38AC9001',3,3,'2026-10-15 05:00:00',@s4);
CALL sp_check_out(2,@s4,'2026-10-15 07:00:00',@b4); -- exactly 2 x 80
CALL sp_record_payment(2,@b4,NULL,160,'CARD','DEMO-CARD-001','seed-pay-05',@p);
CALL sp_issue_fine(2,@s4,300,'Vehicle blocked the emergency access lane',@f3);
CALL sp_request_waiver(2,@f3,300,'Driver requested first-time leniency',@w3);
CALL sp_decide_waiver(1,@w3,0,0,'Emergency access violation documented; request rejected');

CALL sp_check_in(2,1,'UP16EF7788',2,2,'2026-10-15 06:00:00',@s5);
CALL sp_check_out(2,@s5,'2026-10-15 06:00:00',@b5); -- zero duration still minimum 40
CALL sp_record_payment(2,@b5,NULL,40,'CASH',NULL,'seed-pay-06',@p);

CALL sp_check_in(3,2,'DL5SXY2468',1,5,'2026-10-15 08:00:00',@s6);
CALL sp_check_out(3,@s6,'2026-10-15 09:00:00.000001',@b6); -- 1 microsecond over: 2 x 25
CALL sp_record_payment(3,@b6,NULL,50,'UPI','DEMO-UPI-002','seed-pay-07',@p);

CALL sp_check_in(3,2,'HR26DK4321',2,6,'2026-10-15 10:00:00',@s7);
CALL sp_check_out(3,@s7,'2026-10-15 12:00:00',@b7); -- 100 outstanding
CALL sp_issue_fine(3,@s7,200,'Vehicle parked outside the assigned slot',@f4);
CALL sp_request_waiver(3,@f4,100,'Driver disputes the slot instructions; review requested',@w4);

CALL sp_check_in(2,1,'DL2CAF6789',2,4,'2026-10-15 10:00:00',@s8);
CALL sp_check_out(2,@s8,'2026-10-15 12:00:00',@b8); -- 80 outstanding
CALL sp_check_in(2,1,'DL8SCD4567',1,1,'2026-10-15 13:00:00',@s9); -- still occupied

-- Payment retry must return the original receipt without adding another row.
CALL sp_record_payment(2,@b1,NULL,80,'UPI','DEMO-UPI-001','seed-pay-01',@retry_payment);

-- Entries/bills are dated historical examples. Fine, waiver, payment, and audit
-- timestamps intentionally represent the time this demo was loaded.
SELECT 'Seed loaded' AS result, @s9 AS active_session_id;
