package com.vpms.dao;

import com.vpms.model.ParkingBill;
import com.vpms.model.ParkingVisit;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CheckoutRepository {
    record VisitSnapshot(ParkingVisit visit, Instant serverTime) { }
    Optional<VisitSnapshot> activeVisit(long actorId, long locationId, long slotId) throws SQLException;
    Optional<ParkingBill> billForSession(long actorId, long sessionId) throws SQLException;
    List<ParkingBill> billsForLocation(long actorId, long locationId) throws SQLException;
    long checkOut(long actorId, long sessionId) throws SQLException;
}
