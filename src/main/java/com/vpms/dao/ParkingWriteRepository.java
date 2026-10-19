package com.vpms.dao;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;

public interface ParkingWriteRepository {
    record Entry(long sessionId, Instant enteredAt) { }

    BigDecimal outstandingFines(long actorId, String plate) throws SQLException;
    Entry checkIn(long actorId, long locationId, String plate, int categoryId, long slotId) throws SQLException;
}
