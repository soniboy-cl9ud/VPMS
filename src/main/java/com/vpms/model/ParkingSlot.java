package com.vpms.model;

public record ParkingSlot(long id, String code, int categoryId,
                          VehicleCategory category, Availability availability, boolean overdue) {
    public ParkingSlot(long id, String code, int categoryId, VehicleCategory category, Availability availability) {
        this(id, code, categoryId, category, availability, false);
    }
    public enum Availability { AVAILABLE, OCCUPIED, DISABLED }
}
