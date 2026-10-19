package com.vpms.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.math.BigDecimal;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class BillingPolicyTest {
    private final Instant entry = Instant.parse("2026-10-19T06:00:00Z");

    @ParameterizedTest
    @CsvSource({"0,0,1", "60,0,1", "3599,999999000,1", "3600,0,1", "3600,1000,2", "7200,0,2", "7200,1000,3"})
    void minimumAndStartedHourBoundariesMatchDatabasePolicy(long seconds, long nanos, long expected) {
        assertEquals(expected, BillingPolicy.startedHours(entry, entry.plusSeconds(seconds).plusNanos(nanos)));
    }

    @Test
    void amountsUseExactDecimalRateCapturedForTheVisit() {
        assertEquals(new BigDecimal("120.75"), BillingPolicy.estimate(entry, entry.plusSeconds(7200).plusNanos(1000),
                new BigDecimal("40.25")));
    }

    @Test
    void negativeDurationIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> BillingPolicy.startedHours(entry, entry.minusNanos(1000)));
    }

    @Test
    void nonpositiveRatesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> BillingPolicy.estimate(entry, entry, BigDecimal.ZERO));
    }
}
