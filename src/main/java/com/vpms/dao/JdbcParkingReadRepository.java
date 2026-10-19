package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import com.vpms.model.ParkingLocation;
import com.vpms.model.ParkingSlot;
import com.vpms.model.VehicleCategory;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class JdbcParkingReadRepository implements ParkingReadRepository {
    private final ConnectionFactory connections;
    // Read role and assignments from MySQL on every query, including after a role change.
    private static final String ACCESS = """
            u.user_id = ? AND u.is_active = 1
            AND (u.role = 'ADMIN' OR EXISTS (
                SELECT 1 FROM user_location ul
                WHERE ul.user_id = u.user_id AND ul.location_id = l.location_id))
            """;

    public JdbcParkingReadRepository(ConnectionFactory connections) { this.connections = connections; }

    @Override
    public boolean isActiveUser(long userId) throws SQLException {
        try (var connection = connections.openConnection();
             var statement = connection.prepareStatement(
                     "SELECT 1 FROM app_user WHERE user_id = ? AND is_active = 1")) {
            statement.setLong(1, userId);
            try (var rows = statement.executeQuery()) { return rows.next(); }
        }
    }

    @Override
    public List<ParkingLocation> locationsFor(long userId) throws SQLException {
        try (var connection = connections.openConnection();
             var statement = connection.prepareStatement("""
                     SELECT l.location_id, l.code, l.name, l.address, l.is_active
                     FROM parking_location l CROSS JOIN app_user u
                     WHERE
                     """ + ACCESS + " ORDER BY l.name")) {
            statement.setLong(1, userId);
            try (var rows = statement.executeQuery()) {
                List<ParkingLocation> locations = new ArrayList<>();
                while (rows.next()) locations.add(new ParkingLocation(rows.getLong("location_id"),
                        rows.getString("code"), rows.getString("name"), rows.getString("address"),
                        rows.getBoolean("is_active")));
                return List.copyOf(locations);
            }
        }
    }

    @Override
    public List<ParkingSlot> slotsFor(long userId, long locationId) throws SQLException {
        try (var connection = connections.openConnection();
             var statement = connection.prepareStatement("""
                     SELECT s.slot_id, s.slot_code, s.category_id, c.code AS category_code, s.availability,
                            COALESCE(p.maximum_stay_hours IS NOT NULL AND
                              TIMESTAMPDIFF(MICROSECOND, p.entry_at, UTC_TIMESTAMP(6)) >
                              p.maximum_stay_hours * 3600000000, FALSE) AS overdue
                     FROM v_slot_availability s
                     JOIN parking_location l ON l.location_id = s.location_id
                     JOIN vehicle_category c ON c.category_id = s.category_id
                     LEFT JOIN parking_session p ON p.session_id = s.session_id
                     CROSS JOIN app_user u WHERE
                     """ + ACCESS + " AND l.location_id = ? ORDER BY s.slot_code")) {
            statement.setLong(1, userId);
            statement.setLong(2, locationId);
            try (var rows = statement.executeQuery()) {
                List<ParkingSlot> slots = new ArrayList<>();
                while (rows.next()) slots.add(new ParkingSlot(rows.getLong("slot_id"),
                        rows.getString("slot_code"), rows.getInt("category_id"),
                        VehicleCategory.valueOf(rows.getString("category_code")),
                        ParkingSlot.Availability.valueOf(rows.getString("availability")), rows.getBoolean("overdue")));
                return List.copyOf(slots);
            }
        }
    }
}
