package com.vpms.service;

import com.vpms.dao.ParkingReadRepository;
import com.vpms.model.AuthenticatedUser;
import com.vpms.model.ParkingLocation;
import com.vpms.model.ParkingSlot;
import java.sql.SQLException;
import java.util.List;

public final class DashboardService {
    private final ParkingReadRepository parking;

    public DashboardService(ParkingReadRepository parking) { this.parking = parking; }

    public List<ParkingLocation> locations(AuthenticatedUser user) throws SQLException {
        requireActive(user);
        return parking.locationsFor(user.id());
    }

    public List<ParkingSlot> slots(AuthenticatedUser user, long locationId) throws SQLException {
        requireActive(user);
        if (parking.locationsFor(user.id()).stream().noneMatch(location -> location.id() == locationId)) {
            throw new SecurityException("Location access denied.");
        }
        return parking.slotsFor(user.id(), locationId);
    }

    private void requireActive(AuthenticatedUser user) throws SQLException {
        if (user == null || !parking.isActiveUser(user.id())) {
            throw new SecurityException("Your session is no longer active. Please sign in again.");
        }
    }
}
