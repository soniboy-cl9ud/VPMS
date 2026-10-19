package com.vpms.model;

public record ParkingSlot(long id, String code, String category, Availability availability) {
    public enum Availability { AVAILABLE, OCCUPIED, DISABLED }
}
