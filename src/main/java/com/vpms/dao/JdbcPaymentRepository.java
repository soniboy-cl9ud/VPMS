package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import java.sql.*;
import java.util.*;

public final class JdbcPaymentRepository implements PaymentRepository {
    @FunctionalInterface interface Connections { Connection open() throws SQLException; }
    private final Connections connections;
    private static final String ACCESS = """
            u.user_id=? AND u.is_active=1 AND (u.role='ADMIN' OR EXISTS (
              SELECT 1 FROM user_location ul WHERE ul.user_id=u.user_id AND ul.location_id=l.location_id))
            """;
    static final String RECEIPTS = """
            SELECT p.*, l.name AS location_name, v.registration_number, collector.display_name AS collector_name
            FROM v_payment_receipt p JOIN parking_location l ON l.location_id=p.location_id
            JOIN vehicle v ON v.vehicle_id=p.vehicle_id
            JOIN app_user collector ON collector.user_id=p.collected_by CROSS JOIN app_user u WHERE
            """;
    public JdbcPaymentRepository(ConnectionFactory factory) { this(factory::openConnection); }
    JdbcPaymentRepository(Connections connections) { this.connections = connections; }
    private List<PaymentTarget> queryTargets(Connection connection, long actor, long location, PaymentKind kind, Long id)
            throws SQLException {
        boolean parking = kind == PaymentKind.PARKING;
        String sql = "SELECT x." + (parking ? "bill_id" : "fine_id") + " AS target_id, x.session_id, s.location_id, "
                + "v.registration_number, x.amount, x.paid_amount, x.outstanding_amount, "
                + (parking ? "0 AS waived_amount, 'Parking charge' AS description FROM v_bill_balance x "
                           : "x.waived_amount, x.reason AS description FROM v_fine_balance x ")
                + "JOIN parking_session s ON s.session_id=x.session_id "
                + "JOIN parking_location l ON l.location_id=s.location_id "
                + "JOIN vehicle v ON v.vehicle_id=s.vehicle_id CROSS JOIN app_user u WHERE " + ACCESS
                + " AND l.location_id=?" + (id == null ? "" : " AND x." + (parking ? "bill_id" : "fine_id") + "=?")
                + " ORDER BY target_id DESC";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, actor); statement.setLong(2, location);
            if (id != null) statement.setLong(3, id);
            try (var rows = statement.executeQuery()) {
                List<PaymentTarget> result = new ArrayList<>();
                while (rows.next()) result.add(new PaymentTarget(kind, rows.getLong("target_id"),
                        rows.getLong("location_id"), rows.getLong("session_id"), rows.getString("registration_number"),
                        rows.getString("description"), rows.getBigDecimal("amount"), rows.getBigDecimal("paid_amount"),
                        rows.getBigDecimal("waived_amount"), rows.getBigDecimal("outstanding_amount")));
                return List.copyOf(result);
            }
        }
    }
    @Override public List<PaymentTarget> targets(long actor, long location) throws SQLException {
        try (var connection = connections.open()) {
            var result = new ArrayList<>(queryTargets(connection, actor, location, PaymentKind.PARKING, null));
            result.addAll(queryTargets(connection, actor, location, PaymentKind.FINE, null));
            return List.copyOf(result);
        }
    }
    @Override public Optional<PaymentTarget> target(long actor, long location, PaymentKind kind, long id) throws SQLException {
        try (var connection = connections.open()) { return queryTargets(connection, actor, location, kind, id).stream().findFirst(); }
    }
    @Override public List<PaymentReceipt> receipts(long actor, long location) throws SQLException {
        try (var connection = connections.open();
             var statement = connection.prepareStatement(RECEIPTS + ACCESS + " AND l.location_id=? ORDER BY p.payment_id DESC")) {
            statement.setLong(1, actor); statement.setLong(2, location);
            try (var rows = statement.executeQuery()) {
                List<PaymentReceipt> result = new ArrayList<>();
                while (rows.next()) result.add(receipt(rows));
                return List.copyOf(result);
            }
        }
    }
    @Override public Optional<PaymentReceipt> receiptByKey(long actor, String key) throws SQLException {
        try (var connection = connections.open(); var statement = connection.prepareStatement(RECEIPTS + ACCESS
                + " AND p.collected_by=u.user_id AND p.request_key=?")) {
            statement.setLong(1, actor); statement.setString(2, key);
            try (var rows = statement.executeQuery()) { return rows.next() ? Optional.of(receipt(rows)) : Optional.empty(); }
        }
    }
    static PaymentReceipt receipt(ResultSet rows) throws SQLException {
        var kind = PaymentKind.valueOf(rows.getString("purpose"));
        return new PaymentReceipt(rows.getLong("payment_id"), kind,
                rows.getLong(kind == PaymentKind.PARKING ? "bill_id" : "fine_id"), rows.getLong("location_id"),
                rows.getString("location_name"), rows.getString("registration_number"), rows.getBigDecimal("amount"),
                PaymentMethod.valueOf(rows.getString("method")), rows.getString("external_reference"),
                rows.getString("request_key"), rows.getLong("collected_by"), rows.getString("collector_name"),
                rows.getTimestamp("paid_at", Calendar.getInstance(TimeZone.getTimeZone("UTC"))).toInstant());
    }
    @Override public long record(long actor, PaymentDraft draft) throws SQLException {
        for (int attempt=1; ; attempt++) {
            try { return recordAttempt(actor, draft); }
            catch (SQLException failure) {
                if (attempt >= 3 || (failure.getErrorCode()!=1213 && failure.getErrorCode()!=1205)) throw failure;
                try { Thread.sleep(100L * attempt); }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt(); throw new SQLException("Payment retry interrupted.", "HY008");
                }
            }
        }
    }
    private long recordAttempt(long actor, PaymentDraft draft) throws SQLException {
        try (var connection = connections.open()) {
            if (!connection.getAutoCommit()) throw new SQLException("Payment requires auto-commit.", "25000");
            try (var call = connection.prepareCall("{CALL sp_record_payment(?, ?, ?, ?, ?, ?, ?, ?)}")) {
                call.setLong(1, actor);
                if (draft.kind() == PaymentKind.PARKING) { call.setLong(2, draft.targetId()); call.setNull(3, Types.BIGINT); }
                else { call.setNull(2, Types.BIGINT); call.setLong(3, draft.targetId()); }
                call.setBigDecimal(4, draft.amount()); call.setString(5, draft.method().name());
                if (draft.reference() == null) call.setNull(6, Types.VARCHAR); else call.setString(6, draft.reference());
                call.setString(7, draft.requestKey()); call.registerOutParameter(8, Types.BIGINT); call.execute();
                long receiptId = call.getLong(8);
                if (call.wasNull() || receiptId<=0) throw new SQLException("Verify payment in receipts.", "08007");
                return receiptId;
            }
        }
    }
}
