package com.vpms.service;

import com.vpms.dao.VehicleHistoryRepository;
import com.vpms.model.*;
import java.sql.SQLException;

public final class VehicleHistoryService {
    private final VehicleHistoryRepository history;
    public VehicleHistoryService(VehicleHistoryRepository history) { this.history=history; }
    public VehicleHistory search(AuthenticatedUser actor, String plate) throws SQLException {
        if (actor == null || actor.role()!=UserRole.ADMIN) throw new SecurityException("Vehicle history is available to administrators only.");
        return history.searchAdmin(actor.id(), Vehicle.normalizeRegistration(plate));
    }
}
