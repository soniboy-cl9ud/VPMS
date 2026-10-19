package com.vpms.service;

import com.vpms.dao.ParkingWriteRepository;
import com.vpms.model.*;
import java.sql.SQLException;

public final class CheckInService {
    private final DashboardService dashboard;
    private final ParkingWriteRepository parking;

    public CheckInService(DashboardService dashboard, ParkingWriteRepository parking) {
        this.dashboard = dashboard;
        this.parking = parking;
    }

    public CheckInResult assign(AuthenticatedUser actor, long locationId, long slotId, String plate)
            throws SQLException, CheckInException {
        var location = dashboard.locations(actor).stream().filter(value -> value.id() == locationId)
                .findFirst().orElseThrow(() -> new SecurityException("Location access denied."));
        if (!location.active()) throw new CheckInException("This parking location is inactive.");
        var slot = dashboard.slots(actor, locationId).stream().filter(value -> value.id() == slotId)
                .findFirst().orElseThrow(() -> new CheckInException("Select a slot at this parking location."));
        if (slot.availability() != ParkingSlot.Availability.AVAILABLE) {
            throw new CheckInException("This slot is no longer available. Select another available slot.");
        }
        Vehicle vehicle = switch (slot.category()) {
            case TWO_WHEELER -> new TwoWheeler(plate);
            case LIGHT_FOUR_WHEELER -> new LightFourWheeler(plate);
            case HEAVY_FOUR_WHEELER -> new HeavyFourWheeler(plate);
        };
        var fines = parking.outstandingFines(actor.id(), vehicle.getRegistrationNumber());
        try {
            var entry = parking.checkIn(actor.id(), locationId, vehicle.getRegistrationNumber(), slot.categoryId(), slot.id());
            return new CheckInResult(entry.sessionId(), locationId, slot.id(), vehicle.getRegistrationNumber(),
                    slot.code(), entry.enteredAt(), fines);
        } catch (SQLException failure) {
            if ("45000".equals(failure.getSQLState()) || failure.getErrorCode() == 1062) {
                String reason = failure.getMessage() == null ? "" : failure.getMessage();
                if (reason.contains("Vehicle category does not match"))
                    throw new CheckInException("This vehicle is registered in another category. Choose a matching slot.");
                if (reason.contains("No applicable parking rate"))
                    throw new CheckInException("No parking rate is configured for this slot category.");
                if (reason.contains("Inactive user or access denied"))
                    throw new CheckInException("Your account no longer has access to this location. Sign in again.");
                throw new CheckInException("Assignment was rejected. The vehicle may already be parked or the slot "
                        + "may have changed. Refresh and choose an available slot.");
            }
            throw failure;
        }
    }
}
