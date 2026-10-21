package com.vpms.dao;

import com.vpms.model.*;
import java.sql.SQLException;
import java.util.List;

public interface SlotManagementRepository {
    boolean isAdmin(long actor) throws SQLException;
    List<ManagedSlot> slots(long actor, long location) throws SQLException;
    long add(long actor, long location, String code, VehicleCategory category) throws SQLException;
    void setEnabled(long actor, long location, long slot, boolean enabled) throws SQLException;
}
