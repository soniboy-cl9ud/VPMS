package com.vpms.model;

public final class LightFourWheeler extends Vehicle {
    public LightFourWheeler(String registrationNumber) {
        super(registrationNumber);
    }

    @Override
    public VehicleCategory getCategory() {
        return VehicleCategory.LIGHT_FOUR_WHEELER;
    }
}
