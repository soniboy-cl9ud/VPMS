package com.vpms.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/** Preview only; MySQL calculates the authoritative bill at checkout. */
public final class BillingPolicy {
    private BillingPolicy() { }

    public static long startedHours(Instant entry, Instant exit) {
        Duration elapsed = Duration.between(entry, exit);
        if (elapsed.isNegative()) throw new IllegalArgumentException("Exit cannot be before entry.");
        long hours = elapsed.getSeconds() / 3600;
        if (elapsed.getSeconds() % 3600 != 0 || elapsed.getNano() != 0) hours++;
        return Math.max(1, hours);
    }

    public static BigDecimal estimate(Instant entry, Instant exit, BigDecimal hourlyRate) {
        if (hourlyRate == null || hourlyRate.signum() <= 0) throw new IllegalArgumentException("A positive rate is required.");
        return hourlyRate.multiply(BigDecimal.valueOf(startedHours(entry, exit)));
    }
}
