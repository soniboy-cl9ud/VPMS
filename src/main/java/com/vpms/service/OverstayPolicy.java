package com.vpms.service;

import com.vpms.model.OverstayTerms;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/** Preview only. The checkout procedure assesses the final fine using the same boundaries. */
public final class OverstayPolicy {
    private OverstayPolicy() { }

    public static long intervals(Instant entry, Instant exit, OverstayTerms terms) {
        Duration stay = Duration.between(entry, exit);
        if (stay.isNegative()) throw new IllegalArgumentException("Exit cannot be before entry.");
        if (terms == null) return 0; // Visits that began before this policy remain exempt.
        Duration extra = stay.minusHours(terms.maximumHours());
        if (extra.isNegative() || extra.isZero()) return 0;
        long seconds = terms.intervalMinutes() * 60L;
        return extra.getSeconds() / seconds
                + (extra.getSeconds() % seconds != 0 || extra.getNano() != 0 ? 1 : 0);
    }

    public static BigDecimal estimate(Instant entry, Instant exit, OverstayTerms terms) {
        return terms == null ? BigDecimal.ZERO : terms.finePerInterval()
                .multiply(BigDecimal.valueOf(intervals(entry, exit, terms)));
    }
}
