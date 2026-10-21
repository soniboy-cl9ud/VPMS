package com.vpms.dao;

import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import java.sql.*;
import java.util.*;

public final class JdbcSlotManagementRepository implements SlotManagementRepository {
    private final ConnectionFactory connections;
    public JdbcSlotManagementRepository(ConnectionFactory connections) { this.connections=connections; }
    @Override public boolean isAdmin(long actor) throws SQLException {
        try(var connection=connections.openConnection(); var statement=connection.prepareStatement(
                "SELECT 1 FROM app_user WHERE user_id=? AND is_active=1 AND role='ADMIN'")) {
            statement.setLong(1,actor);
            try(var rows=statement.executeQuery()) { return rows.next(); }
        }
    }
    @Override public List<ManagedSlot> slots(long actor,long location) throws SQLException {
        try(var connection=connections.openConnection(); var statement=connection.prepareStatement("""
                SELECT s.slot_id,s.slot_code,c.code,s.is_enabled,s.availability,v.registration_number
                FROM v_slot_availability s JOIN vehicle_category c ON c.category_id=s.category_id
                LEFT JOIN parking_session p ON p.session_id=s.session_id
                LEFT JOIN vehicle v ON v.vehicle_id=p.vehicle_id
                WHERE s.location_id=? AND EXISTS(SELECT 1 FROM app_user u
                  WHERE u.user_id=? AND u.is_active=1 AND u.role='ADMIN') ORDER BY s.slot_code
                """)) {
            statement.setLong(1,location);statement.setLong(2,actor);
            try(var rows=statement.executeQuery()) {
                var result=new ArrayList<ManagedSlot>();
                while(rows.next()) result.add(new ManagedSlot(rows.getLong(1),rows.getString(2),
                        VehicleCategory.valueOf(rows.getString(3)),rows.getBoolean(4),rows.getString(5),rows.getString(6)));
                return List.copyOf(result);
            }
        }
    }
    @Override public long add(long actor,long location,String code,VehicleCategory category) throws SQLException {
        try(var connection=connections.openConnection();var call=connection.prepareCall("{CALL sp_add_slot(?,?,?,?,?)}")) {
            call.setLong(1,actor);call.setLong(2,location);call.setString(3,code);call.setString(4,category.name());
            call.registerOutParameter(5,Types.BIGINT);call.execute();long id=call.getLong(5);
            if(call.wasNull() || id<=0) throw new SQLException("Refresh slot configuration before retrying.","08007");
            return id;
        }
    }
    @Override public void setEnabled(long actor,long location,long slot,boolean enabled) throws SQLException {
        try(var connection=connections.openConnection();var call=connection.prepareCall("{CALL sp_set_slot_enabled(?,?,?,?)}")) {
            call.setLong(1,actor);call.setLong(2,location);call.setLong(3,slot);call.setBoolean(4,enabled);call.execute();
        }
    }
}
