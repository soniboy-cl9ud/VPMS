package com.vpms.service;

import com.vpms.dao.CheckoutRepository;
import com.vpms.model.*;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class CheckoutService {
    private final DashboardService dashboard;
    private final CheckoutRepository parking;

    public CheckoutService(DashboardService dashboard, CheckoutRepository parking) {
        this.dashboard = dashboard; this.parking = parking;
    }

    private void requireLocation(AuthenticatedUser user, long locationId) throws SQLException {
        if (dashboard.locations(user).stream().noneMatch(location -> location.id() == locationId))
            throw new SecurityException("Location access denied.");
    }

    public CheckoutPreview preview(AuthenticatedUser user, long locationId, long slotId)
            throws SQLException, CheckoutException {
        requireLocation(user, locationId);
        var snapshot = parking.activeVisit(user.id(), locationId, slotId)
                .orElseThrow(() -> new CheckoutException("This slot no longer has an active visit. Refresh the dashboard."));
        var visit = snapshot.visit();
        return new CheckoutPreview(visit, snapshot.serverTime(), BillingPolicy.startedHours(visit.enteredAt(), snapshot.serverTime()),
                BillingPolicy.estimate(visit.enteredAt(), snapshot.serverTime(), visit.hourlyRate()),
                OverstayPolicy.intervals(visit.enteredAt(), snapshot.serverTime(), visit.overstayTerms()),
                OverstayPolicy.estimate(visit.enteredAt(), snapshot.serverTime(), visit.overstayTerms()));
    }

    public List<ParkingBill> bills(AuthenticatedUser user, long locationId) throws SQLException {
        requireLocation(user, locationId);
        return parking.billsForLocation(user.id(), locationId);
    }

    public CheckoutResult checkout(AuthenticatedUser user, long locationId, long slotId, long expectedSessionId)
            throws SQLException, CheckoutException {
        requireLocation(user, locationId);
        if (expectedSessionId <= 0) throw new CheckoutException("Review the parked vehicle before checkout.");
        var snapshot = parking.activeVisit(user.id(), locationId, slotId);
        if (snapshot.isEmpty() || snapshot.get().visit().sessionId() != expectedSessionId
                || snapshot.get().visit().slotId() != slotId || snapshot.get().visit().locationId() != locationId) {
            var existing = existingBill(user, locationId, slotId, expectedSessionId);
            if (existing.isPresent()) return recovered(existing.get());
            throw new CheckoutException("The parked vehicle has changed. Refresh and review the occupied slot again.");
        }
        long billId;
        try {
            billId = parking.checkOut(user.id(), expectedSessionId);
        } catch (SQLException failure) {
            // A concurrent checkout or a dropped COMMIT response may already have created this bill.
            try {
                var existing = existingBill(user, locationId, slotId, expectedSessionId);
                if (existing.isPresent()) return recovered(existing.get());
            } catch (SQLException lookupFailure) { failure.addSuppressed(lookupFailure); }
            if ("45000".equals(failure.getSQLState())) {
                throw new CheckoutException("Checkout was rejected. Refresh and check the visit and your location access.");
            }
            throw failure;
        }
        // The write is confirmed. A failed detail read must not turn it into a failed checkout.
        Optional<ParkingBill> details;
        try { details = existingBill(user, locationId, slotId, expectedSessionId).filter(bill -> bill.billId() == billId); }
        catch (SQLException unavailable) { details = Optional.empty(); }
        return new CheckoutResult(billId, expectedSessionId, details, false);
    }

    private Optional<ParkingBill> existingBill(AuthenticatedUser user, long locationId, long slotId, long sessionId)
            throws SQLException {
        return parking.billForSession(user.id(), sessionId)
                .filter(bill -> bill.sessionId() == sessionId && bill.locationId() == locationId && bill.slotId() == slotId);
    }

    private static CheckoutResult recovered(ParkingBill bill) {
        return new CheckoutResult(bill.billId(), bill.sessionId(), Optional.of(bill), true);
    }
}
