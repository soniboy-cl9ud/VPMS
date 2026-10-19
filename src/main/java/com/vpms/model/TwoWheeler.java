package com.vpms.model;

public final class TwoWheeler extends Vehicle {
    public TwoWheeler(String registrationNumber) {
        super(registrationNumber);
    }

    @Override
    public VehicleCategory getCategory() {
        return VehicleCategory.TWO_WHEELER;
    }
}
