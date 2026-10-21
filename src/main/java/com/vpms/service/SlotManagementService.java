package com.vpms.service;

import com.vpms.dao.SlotManagementRepository;
import com.vpms.model.*;
import java.sql.SQLException;
import java.util.*;

public final class SlotManagementService {
    private final DashboardService dashboard;
    private final SlotManagementRepository slots;
    public SlotManagementService(DashboardService dashboard,SlotManagementRepository slots) {
        this.dashboard=dashboard;this.slots=slots;
    }
    private void access(AuthenticatedUser user,long location) throws SQLException {
        if(user==null || user.role()!=UserRole.ADMIN || !slots.isAdmin(user.id()))
            throw new SecurityException("Only an active Admin can manage parking slots.");
        if(dashboard.locations(user).stream().noneMatch(value -> value.id()==location))
            throw new SecurityException("Location access denied.");
    }
    public static String normalizeCode(String code) {
        String value=code==null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if(!value.matches("[A-Z0-9][A-Z0-9_-]{0,19}"))
            throw new IllegalArgumentException("Use 1–20 letters, numbers, hyphens or underscores; start with a letter or number.");
        return value;
    }
    public List<ManagedSlot> list(AuthenticatedUser user,long location) throws SQLException {
        access(user,location);return slots.slots(user.id(),location);
    }
    public long add(AuthenticatedUser user,long location,String code,VehicleCategory category) throws SQLException {
        access(user,location);String normalized=normalizeCode(code);
        if(category==null) throw new IllegalArgumentException("Choose a vehicle category.");
        try { return slots.add(user.id(),location,normalized,category); }
        catch(SQLException failure) { throw safe(failure); }
    }
    public void setEnabled(AuthenticatedUser user,long location,long slot,boolean enabled) throws SQLException {
        access(user,location);
        if(slot<=0) throw new IllegalArgumentException("Select a slot.");
        try { slots.setEnabled(user.id(),location,slot,enabled); }
        catch(SQLException failure) { throw safe(failure); }
    }
    private SQLException safe(SQLException failure) {
        if("45000".equals(failure.getSQLState()) || failure.getErrorCode()==1062)
            throw new IllegalArgumentException("Slot change rejected. Refresh and check the location, slot code, category and Admin access.");
        return failure;
    }
}
