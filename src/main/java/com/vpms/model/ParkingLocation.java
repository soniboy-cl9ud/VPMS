package com.vpms.model;

public record ParkingLocation(long id, String code, String name, String address, boolean active) {
    @Override
    public String toString() {
        return name + " (" + code + ")" + (active ? "" : " — inactive");
    }
}
