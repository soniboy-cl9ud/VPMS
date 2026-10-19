package com.vpms.model;

/** Codes match database/seed_data.sql; rates belong to locations, not vehicles. */
public enum VehicleCategory {
    TWO_WHEELER("Two wheeler"),
    LIGHT_FOUR_WHEELER("Light four wheeler"),
    HEAVY_FOUR_WHEELER("Heavy four wheeler");

    private final String displayName;

    VehicleCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
