package com.vpms.model;

public final class HeavyFourWheeler extends Vehicle {
    public HeavyFourWheeler(String registrationNumber) {
        super(registrationNumber);
    }

    @Override
    public VehicleCategory getCategory() {
        return VehicleCategory.HEAVY_FOUR_WHEELER;
    }
}
