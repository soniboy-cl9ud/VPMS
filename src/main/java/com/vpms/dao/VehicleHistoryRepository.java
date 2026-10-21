package com.vpms.dao;

import com.vpms.model.VehicleHistory;
import java.sql.SQLException;

public interface VehicleHistoryRepository {
    VehicleHistory searchAdmin(long actorId, String normalizedPlate) throws SQLException;
}
