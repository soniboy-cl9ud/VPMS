package com.vpms.model;

import java.math.BigDecimal;

/** Immutable policy copied from the location when a visit begins. */
public record OverstayTerms(int maximumHours, int intervalMinutes, BigDecimal finePerInterval) {
    public OverstayTerms {
        if (maximumHours <= 0 || intervalMinutes <= 0 || finePerInterval == null
                || finePerInterval.signum() <= 0 || finePerInterval.scale() > 2)
            throw new IllegalArgumentException("A positive stay limit, interval and money amount are required.");
    }
}
