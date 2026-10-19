package com.vpms.model;

public record ParkingSlot(long id, String code, int categoryId,
                          VehicleCategory category, Availability availability) {
    public enum Availability { AVAILABLE, OCCUPIED, DISABLED }
}
