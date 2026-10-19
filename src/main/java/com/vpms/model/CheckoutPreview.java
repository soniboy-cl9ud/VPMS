package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record CheckoutPreview(ParkingVisit visit, Instant estimatedAt, long billedHours,
                              BigDecimal estimatedAmount) { }
