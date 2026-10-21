package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import java.math.BigDecimal;
import java.sql.*;
import java.time.Instant;
import java.util.*;

public final class JdbcFineRepository implements FineRepository {
    @FunctionalInterface interface Connections { Connection open() throws SQLException; }
    private final Connections connections;
    private static final String ACCESS="""
            u.user_id=? AND u.is_active=1 AND (u.role='ADMIN' OR EXISTS (
              SELECT 1 FROM user_location ul WHERE ul.user_id=u.user_id AND ul.location_id=s.location_id))
              AND s.location_id=?
            """;
    public JdbcFineRepository(ConnectionFactory factory) { this(factory::openConnection); }
    JdbcFineRepository(Connections connections) { this.connections=connections; }
    private static Instant time(ResultSet rows,String name) throws SQLException {
        var timestamp=rows.getTimestamp(name,Calendar.getInstance(TimeZone.getTimeZone("UTC")));
        return timestamp==null ? null : timestamp.toInstant();
    }
    private static PreparedStatement scoped(Connection connection,String sql,long actor,long location) throws SQLException {
        var statement=connection.prepareStatement(sql); statement.setLong(1,actor); statement.setLong(2,location); return statement;
    }
    @Override public UserRole currentRole(long actor) throws SQLException {
        try(var connection=connections.open();var statement=connection.prepareStatement("SELECT role FROM app_user WHERE user_id=? AND is_active=1")) {
            statement.setLong(1,actor);
            try(var rows=statement.executeQuery()) {
                if(!rows.next()) throw new SecurityException("Your session is no longer active. Sign in again.");
                return UserRole.valueOf(rows.getString(1));
            }
        }
    }
    @Override public List<FineVisit> visits(long actor,long location) throws SQLException {
        try(var connection=connections.open();var statement=scoped(connection,"""
                SELECT s.session_id,s.location_id,v.registration_number,sl.slot_code,s.entry_at,s.exit_at
                FROM parking_session s JOIN vehicle v ON v.vehicle_id=s.vehicle_id
                JOIN parking_slot sl ON sl.slot_id=s.slot_id CROSS JOIN app_user u WHERE
                """+ACCESS+" ORDER BY s.exit_at IS NULL DESC,s.entry_at DESC,s.session_id DESC",actor,location);
            var rows=statement.executeQuery()) {
            List<FineVisit> result=new ArrayList<>();
            while(rows.next()) result.add(new FineVisit(rows.getLong("session_id"),rows.getLong("location_id"),
                    rows.getString("registration_number"),rows.getString("slot_code"),time(rows,"entry_at"),time(rows,"exit_at")));
            return List.copyOf(result);
        }
    }
    @Override public List<FineRecord> fines(long actor,long location) throws SQLException {
        try(var connection=connections.open();var statement=scoped(connection,"""
                SELECT f.*,s.location_id,v.registration_number,sl.slot_code,issuer.display_name AS issuer_name
                FROM v_fine_balance f JOIN parking_session s ON s.session_id=f.session_id
                JOIN vehicle v ON v.vehicle_id=s.vehicle_id JOIN parking_slot sl ON sl.slot_id=s.slot_id
                JOIN app_user issuer ON issuer.user_id=f.issued_by CROSS JOIN app_user u WHERE
                """+ACCESS+" ORDER BY f.fine_id DESC",actor,location);var rows=statement.executeQuery()) {
            List<FineRecord> result=new ArrayList<>();
            while(rows.next()) result.add(new FineRecord(rows.getLong("fine_id"),rows.getLong("session_id"),rows.getLong("location_id"),
                    rows.getString("registration_number"),rows.getString("slot_code"),rows.getString("kind"),rows.getString("reason"),
                    rows.getBigDecimal("amount"),rows.getBigDecimal("paid_amount"),rows.getBigDecimal("waived_amount"),
                    rows.getBigDecimal("outstanding_amount"),rows.getLong("issued_by"),rows.getString("issuer_name"),time(rows,"issued_at")));
            return List.copyOf(result);
        }
    }
    @Override public List<WaiverRecord> waivers(long actor,long location) throws SQLException {
        try(var connection=connections.open();var statement=scoped(connection,"""
                SELECT w.*,s.session_id,s.location_id,v.registration_number,f.outstanding_amount,
                       requester.display_name AS requester_name,decider.display_name AS decider_name
                FROM waiver_request w JOIN v_fine_balance f ON f.fine_id=w.fine_id
                JOIN parking_session s ON s.session_id=f.session_id JOIN vehicle v ON v.vehicle_id=s.vehicle_id
                JOIN app_user requester ON requester.user_id=w.requested_by
                LEFT JOIN app_user decider ON decider.user_id=w.decided_by CROSS JOIN app_user u WHERE
                """+ACCESS+" ORDER BY w.waiver_id DESC",actor,location);var rows=statement.executeQuery()) {
            List<WaiverRecord> result=new ArrayList<>();
            while(rows.next()) result.add(new WaiverRecord(rows.getLong("waiver_id"),rows.getLong("fine_id"),rows.getLong("session_id"),
                    rows.getLong("location_id"),rows.getString("registration_number"),rows.getBigDecimal("requested_amount"),
                    rows.getString("request_reason"),rows.getLong("requested_by"),rows.getString("requester_name"),time(rows,"requested_at"),
                    rows.getString("status"),rows.getBigDecimal("approved_amount"),rows.getObject("decided_by")==null ? null : rows.getLong("decided_by"),
                    rows.getString("decider_name"),time(rows,"decided_at"),rows.getString("decision_reason"),rows.getBigDecimal("outstanding_amount")));
            return List.copyOf(result);
        }
    }
    @FunctionalInterface private interface Call<T> { T run(Connection connection) throws SQLException; }
    private <T> T write(Call<T> work) throws SQLException {
        for(int attempt=1;;attempt++) {
            try(var connection=connections.open()) {
                if(!connection.getAutoCommit()) throw new SQLException("Fine operations require auto-commit.","25000");
                return work.run(connection);
            } catch(SQLException failure) {
                if(attempt>=3 || (failure.getErrorCode()!=1213 && failure.getErrorCode()!=1205)) throw failure;
                try { Thread.sleep(100L*attempt); }
                catch(InterruptedException interrupted) { Thread.currentThread().interrupt();throw new SQLException("Fine retry interrupted.","HY008"); }
            }
        }
    }
    private long create(String sql,long actor,long entity,BigDecimal amount,String reason) throws SQLException {
        return write(connection -> {
            try(var call=connection.prepareCall(sql)) {
                call.setLong(1,actor);call.setLong(2,entity);call.setBigDecimal(3,amount);call.setString(4,reason);
                call.registerOutParameter(5,Types.BIGINT);call.execute();long id=call.getLong(5);
                if(call.wasNull() || id<=0) throw new SQLException("Verify the result in fines and waiver history.","08007");
                return id;
            }
        });
    }
    @Override public long issue(long actor,long session,BigDecimal amount,String reason) throws SQLException {
        return create("{CALL sp_issue_fine(?, ?, ?, ?, ?)}",actor,session,amount,reason);
    }
    @Override public long request(long actor,long fine,BigDecimal amount,String reason) throws SQLException {
        return create("{CALL sp_request_waiver(?, ?, ?, ?, ?)}",actor,fine,amount,reason);
    }
    @Override public void decide(long actor,long waiver,boolean approve,BigDecimal amount,String reason) throws SQLException {
        write(connection -> {
            try(var call=connection.prepareCall("{CALL sp_decide_waiver(?, ?, ?, ?, ?)}")) {
                call.setLong(1,actor);call.setLong(2,waiver);call.setBoolean(3,approve);call.setBigDecimal(4,amount);call.setString(5,reason);call.execute();
                return null;
            }
        });
    }
}
