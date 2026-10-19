package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Calendar;
import java.util.TimeZone;

/** Supported procedures own their transactions; never wrap these CALLs in another transaction. */
public final class JdbcParkingWriteRepository implements ParkingWriteRepository {
    @FunctionalInterface
    interface Connections { Connection open() throws SQLException; }
    private final Connections connections;

    public JdbcParkingWriteRepository(ConnectionFactory factory) { this(factory::openConnection); }
    JdbcParkingWriteRepository(Connections connections) { this.connections = connections; }

    @Override
    public BigDecimal outstandingFines(long actorId, String plate) throws SQLException {
        try (var connection = connections.open();
             var statement = connection.prepareStatement("""
                     SELECT COALESCE(SUM(f.outstanding_amount), 0)
                     FROM v_fine_balance f JOIN vehicle v ON v.vehicle_id = f.vehicle_id
                     JOIN app_user u ON u.user_id = ? AND u.is_active = 1
                     WHERE v.registration_number = ?
                     """)) {
            statement.setLong(1, actorId);
            statement.setString(2, plate);
            try (var rows = statement.executeQuery()) { rows.next(); return rows.getBigDecimal(1); }
        }
    }

    @Override
    public Entry checkIn(long actorId, long locationId, String plate, int categoryId, long slotId)
            throws SQLException {
        // Only definite transaction rollbacks are retried. A network failure may follow COMMIT.
        for (int attempt = 1; ; attempt++) {
            try {
                return attempt(actorId, locationId, plate, categoryId, slotId);
            } catch (SQLException failure) {
                if (attempt >= 3 || (failure.getErrorCode() != 1213 && failure.getErrorCode() != 1205)) throw failure;
                try { Thread.sleep(100L * attempt); }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("Check-in retry interrupted.", "HY008");
                }
            }
        }
    }

    private Entry attempt(long actorId, long locationId, String plate, int categoryId, long slotId)
            throws SQLException {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        try (var connection = connections.open()) {
            if (!connection.getAutoCommit()) throw new SQLException("Check-in requires auto-commit.", "25000");
            java.sql.Timestamp entry;
            // Use the server's clock, avoiding a future entry caused by desktop clock skew.
            try (var statement = connection.prepareStatement("SELECT UTC_TIMESTAMP(6)");
                 var rows = statement.executeQuery()) {
                rows.next();
                entry = rows.getTimestamp(1, utc);
            }
            try (var call = connection.prepareCall("{CALL sp_check_in(?, ?, ?, ?, ?, ?, ?)}")) {
                call.setLong(1, actorId);
                call.setLong(2, locationId);
                call.setString(3, plate);
                call.setInt(4, categoryId);
                call.setLong(5, slotId);
                call.setTimestamp(6, entry, utc);
                call.registerOutParameter(7, Types.BIGINT);
                call.execute();
                long sessionId = call.getLong(7);
                if (call.wasNull() || sessionId <= 0) {
                    throw new SQLException("No check-in receipt was returned; verify slot state.", "08007");
                }
                return new Entry(sessionId, entry.toInstant());
            }
        }
    }
}
