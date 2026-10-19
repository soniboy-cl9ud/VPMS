package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import com.vpms.model.ParkingBill;
import com.vpms.model.ParkingVisit;
import com.vpms.model.OverstayTerms;
import com.vpms.model.OverstayFine;
import java.sql.*;
import java.util.*;

public final class JdbcCheckoutRepository implements CheckoutRepository {
    @FunctionalInterface interface Connections { Connection open() throws SQLException; }
    private final Connections connections;
    private static final String ACCESS = """
            u.user_id = ? AND u.is_active = 1 AND (u.role = 'ADMIN' OR EXISTS (
                SELECT 1 FROM user_location ul WHERE ul.user_id = u.user_id
                AND ul.location_id = l.location_id))
            """;
    private static final String BILLS = """
            SELECT b.bill_id, b.session_id, s.location_id, s.slot_id, l.name AS location_name,
                   sl.slot_code, v.registration_number, s.entry_at, s.exit_at, b.billed_hours,
                   s.hourly_rate, b.amount, b.paid_amount, b.outstanding_amount,
                   f.fine_id, f.billed_intervals, f.amount AS fine_amount, f.paid_amount AS fine_paid,
                   f.waived_amount AS fine_waived, f.outstanding_amount AS fine_due
            FROM v_bill_balance b JOIN parking_session s ON s.session_id = b.session_id
            JOIN parking_location l ON l.location_id = s.location_id
            JOIN parking_slot sl ON sl.slot_id = s.slot_id
            JOIN vehicle v ON v.vehicle_id = s.vehicle_id
            LEFT JOIN v_fine_balance f ON f.session_id = s.session_id AND f.kind = 'OVERSTAY'
            CROSS JOIN app_user u WHERE
            """ + ACCESS;

    public JdbcCheckoutRepository(ConnectionFactory factory) { this(factory::openConnection); }
    JdbcCheckoutRepository(Connections connections) { this.connections = connections; }
    private static Calendar utc() { return Calendar.getInstance(TimeZone.getTimeZone("UTC")); }

    @Override
    public Optional<VisitSnapshot> activeVisit(long actorId, long locationId, long slotId) throws SQLException {
        try (var connection = connections.open();
             var statement = connection.prepareStatement("""
                     SELECT s.session_id, s.location_id, s.slot_id, sl.slot_code, v.registration_number,
                            s.entry_at, s.hourly_rate, s.maximum_stay_hours, s.overstay_interval_minutes,
                            s.overstay_fine_per_interval, UTC_TIMESTAMP(6) AS server_now
                     FROM parking_session s JOIN parking_location l ON l.location_id = s.location_id
                     JOIN parking_slot sl ON sl.slot_id = s.slot_id
                     JOIN vehicle v ON v.vehicle_id = s.vehicle_id CROSS JOIN app_user u WHERE
                     """ + ACCESS + " AND l.location_id = ? AND s.active_slot_id = ?")) {
            statement.setLong(1, actorId);
            statement.setLong(2, locationId);
            statement.setLong(3, slotId);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return Optional.empty();
                var visit = new ParkingVisit(rows.getLong("session_id"), rows.getLong("location_id"),
                        rows.getLong("slot_id"), rows.getString("slot_code"), rows.getString("registration_number"),
                        rows.getTimestamp("entry_at", utc()).toInstant(), rows.getBigDecimal("hourly_rate"),
                        rows.getObject("maximum_stay_hours") == null ? null : new OverstayTerms(
                                rows.getInt("maximum_stay_hours"), rows.getInt("overstay_interval_minutes"),
                                rows.getBigDecimal("overstay_fine_per_interval")));
                return Optional.of(new VisitSnapshot(visit, rows.getTimestamp("server_now", utc()).toInstant()));
            }
        }
    }

    @Override
    public Optional<ParkingBill> billForSession(long actorId, long sessionId) throws SQLException {
        try (var connection = connections.open();
             var statement = connection.prepareStatement(BILLS + " AND s.session_id = ?")) {
            statement.setLong(1, actorId);
            statement.setLong(2, sessionId);
            try (var rows = statement.executeQuery()) { return rows.next() ? Optional.of(bill(rows)) : Optional.empty(); }
        }
    }

    @Override
    public List<ParkingBill> billsForLocation(long actorId, long locationId) throws SQLException {
        try (var connection = connections.open();
             var statement = connection.prepareStatement(BILLS + " AND l.location_id = ? ORDER BY b.bill_id DESC")) {
            statement.setLong(1, actorId);
            statement.setLong(2, locationId);
            try (var rows = statement.executeQuery()) {
                List<ParkingBill> bills = new ArrayList<>();
                while (rows.next()) bills.add(bill(rows));
                return List.copyOf(bills);
            }
        }
    }

    private static ParkingBill bill(ResultSet rows) throws SQLException {
        return new ParkingBill(rows.getLong("bill_id"), rows.getLong("session_id"), rows.getLong("location_id"),
                rows.getLong("slot_id"), rows.getString("location_name"), rows.getString("slot_code"),
                rows.getString("registration_number"), rows.getTimestamp("entry_at", utc()).toInstant(),
                rows.getTimestamp("exit_at", utc()).toInstant(), rows.getLong("billed_hours"),
                rows.getBigDecimal("hourly_rate"), rows.getBigDecimal("amount"),
                rows.getBigDecimal("paid_amount"), rows.getBigDecimal("outstanding_amount"),
                rows.getObject("fine_id") == null ? null : new OverstayFine(rows.getLong("fine_id"),
                        rows.getLong("billed_intervals"), rows.getBigDecimal("fine_amount"),
                        rows.getBigDecimal("fine_paid"), rows.getBigDecimal("fine_waived"), rows.getBigDecimal("fine_due")));
    }

    @Override
    public long checkOut(long actorId, long sessionId) throws SQLException {
        for (int attempt = 1; ; attempt++) {
            try { return checkoutAttempt(actorId, sessionId); }
            catch (SQLException failure) {
                if (attempt >= 3 || (failure.getErrorCode() != 1213 && failure.getErrorCode() != 1205)) throw failure;
                try { Thread.sleep(100L * attempt); }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("Checkout retry interrupted.", "HY008");
                }
            }
        }
    }

    private long checkoutAttempt(long actorId, long sessionId) throws SQLException {
        try (var connection = connections.open()) {
            if (!connection.getAutoCommit()) throw new SQLException("Checkout requires auto-commit.", "25000");
            Timestamp exit;
            try (var statement = connection.prepareStatement("SELECT UTC_TIMESTAMP(6)");
                 var rows = statement.executeQuery()) {
                rows.next(); exit = rows.getTimestamp(1, utc());
            }
            try (var call = connection.prepareCall("{CALL sp_check_out(?, ?, ?, ?)}")) {
                call.setLong(1, actorId);
                call.setLong(2, sessionId);
                call.setTimestamp(3, exit, utc());
                call.registerOutParameter(4, Types.BIGINT);
                call.execute();
                long billId = call.getLong(4);
                if (call.wasNull() || billId <= 0) throw new SQLException("Verify checkout result in bills.", "08007");
                return billId;
            }
        }
    }
}
