package com.vpms.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class VehicleTest {
    @Test
    void subclassesExposeDatabaseCategoryCodesThroughVehicleReference() {
        List<Vehicle> vehicles = List.of(new TwoWheeler("MH12AB1234"),
                new LightFourWheeler("MH12CD5678"), new HeavyFourWheeler("MH12EF9012"));
        assertEquals(List.of("TWO_WHEELER", "LIGHT_FOUR_WHEELER", "HEAVY_FOUR_WHEELER"),
                vehicles.stream().map(vehicle -> vehicle.getCategory().name()).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"mh12ab1234", " MH 12 AB 1234 ", "mh-12-ab-1234"})
    void normalizesPlatesLikeTheDatabaseProcedure(String plate) {
        assertEquals("MH12AB1234", new LightFourWheeler(plate).getRegistrationNumber());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "ABC", "ABCDEFGHIJKLMNOPQRSTU", "MH12@1234", "MH\t12", "東京1234"})
    void rejectsInvalidPlates(String plate) {
        assertThrows(IllegalArgumentException.class, () -> new TwoWheeler(plate));
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB12", "ABCDEFGHIJKLMNOPQRST"})
    void acceptsDatabaseLengthBoundaries(String plate) {
        assertEquals(plate, new HeavyFourWheeler(plate).getRegistrationNumber());
    }

    @Test
    void normalizationDoesNotDependOnComputerLocale() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("IN12AB1234", new TwoWheeler("in12ab1234").getRegistrationNumber());
        } finally {
            Locale.setDefault(original);
        }
    }
}
