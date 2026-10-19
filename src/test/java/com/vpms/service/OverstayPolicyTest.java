package com.vpms.service;

import com.vpms.model.OverstayTerms;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.math.BigDecimal;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class OverstayPolicyTest {
    private final Instant entry = Instant.parse("2026-10-20T06:00:00Z");
    private final OverstayTerms terms = new OverstayTerms(12, 60, new BigDecimal("50.00"));

    @ParameterizedTest
    @CsvSource({"0,0,0", "43199,999999000,0", "43200,0,0", "43200,1000,1",
                "43260,0,1", "46800,0,1", "46800,1000,2", "86400,0,12"})
    void twelveHourThresholdAndStartedExtraHours(long seconds, long nanos, long expected) {
        Instant exit = entry.plusSeconds(seconds).plusNanos(nanos);
        assertEquals(expected, OverstayPolicy.intervals(entry, exit, terms));
        assertEquals(new BigDecimal("50.00").multiply(BigDecimal.valueOf(expected)),
                OverstayPolicy.estimate(entry, exit, terms));
    }

    @Test
    void locationSpecificIntervalsAndFractionalMoneyRemainExact() {
        var custom = new OverstayTerms(8, 30, new BigDecimal("25.50"));
        assertEquals(new BigDecimal("51.00"), OverstayPolicy.estimate(entry, entry.plusSeconds(8*3600+1801), custom));
    }

    @Test
    void legacyVisitsNeverAcquireRetroactiveFines() {
        assertEquals(0, OverstayPolicy.intervals(entry, entry.plusSeconds(864000), null));
        assertEquals(0, OverstayPolicy.estimate(entry, entry.plusSeconds(864000), null).signum());
    }

    @Test
    void invalidTermsAndNegativeDurationAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new OverstayTerms(0, 60, BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> new OverstayTerms(12, 0, BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> new OverstayTerms(12, 60, BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> OverstayPolicy.intervals(entry, entry.minusSeconds(1), terms));
    }
}
