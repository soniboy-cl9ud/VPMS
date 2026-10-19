package com.vpms.dao;

import com.vpms.model.ParkingLocation;
import com.vpms.model.ParkingSlot;
import java.sql.SQLException;
import java.util.List;

public interface ParkingReadRepository {
    boolean isActiveUser(long userId) throws SQLException;
    List<ParkingLocation> locationsFor(long userId) throws SQLException;
    List<ParkingSlot> slotsFor(long userId, long locationId) throws SQLException;
}
