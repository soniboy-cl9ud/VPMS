package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** Role is reloaded from MySQL; every report query also requires an active ADMIN. */
public final class JdbcVehicleHistoryRepository implements VehicleHistoryRepository {
    private final ConnectionFactory connections;
    private static final String ADMIN = " u.user_id=? AND u.is_active=1 AND u.role='ADMIN' AND v.registration_number=? ";
    public JdbcVehicleHistoryRepository(ConnectionFactory connections) { this.connections=connections; }
    private static Calendar utc() { return Calendar.getInstance(TimeZone.getTimeZone("UTC")); }
    private static Instant time(ResultSet rows, String name) throws SQLException {
        Timestamp value=rows.getTimestamp(name, utc()); return value==null ? null : value.toInstant();
    }
    private static PreparedStatement query(Connection connection, String sql, long actor, String plate) throws SQLException {
        var statement=connection.prepareStatement(sql);
        statement.setLong(1, actor); statement.setString(2, plate); return statement;
    }
    @Override public VehicleHistory searchAdmin(long actor, String plate) throws SQLException {
        try (var connection=connections.openConnection()) {
            connection.setReadOnly(true);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            try {
                try (var check=connection.prepareStatement("SELECT 1 FROM app_user WHERE user_id=? AND is_active=1 AND role='ADMIN'")) {
                    check.setLong(1, actor);
                    try (var rows=check.executeQuery()) {
                        if (!rows.next()) throw new SecurityException("Vehicle history is available to active administrators only.");
                    }
                }
                Instant now;
                try (var statement=connection.createStatement(); var rows=statement.executeQuery("SELECT UTC_TIMESTAMP(6)")) {
                    rows.next(); now=rows.getTimestamp(1, utc()).toInstant();
                }
                var visits=visits(connection, actor, plate);
                var fines=fines(connection, actor, plate);
                var receipts=receipts(connection, actor, plate);
                var waivers=waivers(connection, actor, plate);
                connection.commit();
                return new VehicleHistory(plate, now, visits, fines, receipts, waivers);
            } catch (SQLException | RuntimeException failure) {
                try { connection.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }
    private List<VehicleHistory.Visit> visits(Connection connection, long actor, String plate) throws SQLException {
        try (var statement=query(connection, """
                SELECT s.*, l.name AS location_name,l.code AS location_code,l.address,sl.slot_code,c.code AS category_code,
                       entered.display_name AS entered_name,exited.display_name AS exited_name,
                       b.bill_id,b.billed_hours,b.amount AS parking_charge,b.paid_amount AS parking_paid,b.outstanding_amount AS parking_due
                FROM parking_session s JOIN vehicle v ON v.vehicle_id=s.vehicle_id
                JOIN parking_location l ON l.location_id=s.location_id JOIN parking_slot sl ON sl.slot_id=s.slot_id
                JOIN vehicle_category c ON c.category_id=s.category_id JOIN app_user entered ON entered.user_id=s.entered_by
                LEFT JOIN app_user exited ON exited.user_id=s.exited_by LEFT JOIN v_bill_balance b ON b.session_id=s.session_id
                CROSS JOIN app_user u WHERE
                """ + ADMIN + " ORDER BY s.entry_at DESC,s.session_id DESC", actor, plate); var rows=statement.executeQuery()) {
            List<VehicleHistory.Visit> result=new ArrayList<>();
            while (rows.next()) result.add(new VehicleHistory.Visit(rows.getLong("session_id"), rows.getLong("location_id"),
                    rows.getString("location_name"),rows.getString("location_code"),rows.getString("address"),rows.getString("slot_code"),
                    VehicleCategory.valueOf(rows.getString("category_code")),time(rows,"entry_at"),time(rows,"exit_at"),
                    rows.getBigDecimal("hourly_rate"),rows.getString("entered_name"),rows.getString("exited_name"),
                    rows.getObject("maximum_stay_hours")==null ? null : new OverstayTerms(rows.getInt("maximum_stay_hours"),
                            rows.getInt("overstay_interval_minutes"),rows.getBigDecimal("overstay_fine_per_interval")),
                    rows.getObject("bill_id")==null ? null : rows.getLong("bill_id"),rows.getLong("billed_hours"),
                    rows.getBigDecimal("parking_charge"),rows.getBigDecimal("parking_paid"),rows.getBigDecimal("parking_due")));
            return result;
        }
    }
    private List<VehicleHistory.Fine> fines(Connection connection, long actor, String plate) throws SQLException {
        try (var statement=query(connection, """
                SELECT f.*,issuer.display_name AS issuer_name FROM v_fine_balance f
                JOIN vehicle v ON v.vehicle_id=f.vehicle_id JOIN app_user issuer ON issuer.user_id=f.issued_by
                CROSS JOIN app_user u WHERE
                """ + ADMIN + " ORDER BY f.issued_at DESC,f.fine_id DESC", actor, plate); var rows=statement.executeQuery()) {
            List<VehicleHistory.Fine> result=new ArrayList<>();
            while(rows.next()) result.add(new VehicleHistory.Fine(rows.getLong("fine_id"),rows.getLong("session_id"),
                    rows.getString("kind"),rows.getString("reason"),rows.getBigDecimal("amount"),rows.getBigDecimal("paid_amount"),
                    rows.getBigDecimal("waived_amount"),rows.getBigDecimal("outstanding_amount"),rows.getString("issuer_name"),time(rows,"issued_at")));
            return result;
        }
    }
    private List<VehicleHistory.Receipt> receipts(Connection connection, long actor, String plate) throws SQLException {
        String sql=JdbcPaymentRepository.RECEIPTS.replace("SELECT p.*", "SELECT COALESCE(b.session_id,f.session_id) AS payment_session, p.*")
                .replace("CROSS JOIN app_user u WHERE", "LEFT JOIN parking_bill b ON b.bill_id=p.bill_id "
                        + "LEFT JOIN fine f ON f.fine_id=p.fine_id CROSS JOIN app_user u WHERE");
        try (var statement=query(connection,sql+ADMIN+" ORDER BY p.paid_at DESC,p.payment_id DESC", actor, plate);
             var rows=statement.executeQuery()) {
            List<VehicleHistory.Receipt> result=new ArrayList<>();
            while(rows.next()) result.add(new VehicleHistory.Receipt(rows.getLong("payment_session"),JdbcPaymentRepository.receipt(rows)));
            return result;
        }
    }
    private List<VehicleHistory.Waiver> waivers(Connection connection, long actor, String plate) throws SQLException {
        try (var statement=query(connection, """
                SELECT w.*,s.session_id,requester.display_name AS requester_name,decider.display_name AS decider_name
                FROM waiver_request w JOIN fine f ON f.fine_id=w.fine_id JOIN parking_session s ON s.session_id=f.session_id
                JOIN vehicle v ON v.vehicle_id=s.vehicle_id JOIN app_user requester ON requester.user_id=w.requested_by
                LEFT JOIN app_user decider ON decider.user_id=w.decided_by CROSS JOIN app_user u WHERE
                """ + ADMIN + " ORDER BY w.requested_at DESC,w.waiver_id DESC", actor, plate); var rows=statement.executeQuery()) {
            List<VehicleHistory.Waiver> result=new ArrayList<>();
            while(rows.next()) result.add(new VehicleHistory.Waiver(rows.getLong("waiver_id"),rows.getLong("session_id"),rows.getLong("fine_id"),
                    rows.getString("status"),rows.getBigDecimal("requested_amount"),rows.getBigDecimal("approved_amount"),rows.getString("request_reason"),
                    rows.getString("requester_name"),time(rows,"requested_at"),rows.getString("decision_reason"),rows.getString("decider_name"),time(rows,"decided_at")));
            return result;
        }
    }
}
