package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record CheckoutPreview(ParkingVisit visit, Instant estimatedAt, long billedHours,
                              BigDecimal estimatedAmount, long overstayIntervals,
                              BigDecimal estimatedFine) {
    public CheckoutPreview(ParkingVisit visit, Instant estimatedAt, long billedHours, BigDecimal estimatedAmount) {
        this(visit, estimatedAt, billedHours, estimatedAmount, 0, BigDecimal.ZERO);
    }
    public BigDecimal estimatedTotal() { return estimatedAmount.add(estimatedFine); }
}
