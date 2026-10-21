package com.vpms.model;

import java.util.Locale;

/** Immutable vehicle identity. Parking visits and billing are separate entities. */
public abstract class Vehicle {
    private final String registrationNumber;

    protected Vehicle(String registrationNumber) {
        this.registrationNumber = normalizeRegistration(registrationNumber);
    }

    public static String normalizeRegistration(String registrationNumber) {
        if (registrationNumber == null) {
            throw new IllegalArgumentException("Registration number is required.");
        }
        String normalized = registrationNumber.trim().replace(" ", "")
                .replace("-", "").toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z0-9]{4,20}")) {
            throw new IllegalArgumentException(
                    "Use 4–20 letters or digits; spaces and hyphens are allowed.");
        }
        return normalized;
    }

    public final String getRegistrationNumber() {
        return registrationNumber;
    }

    public abstract VehicleCategory getCategory();
}
