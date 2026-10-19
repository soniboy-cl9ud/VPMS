package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record ParkingVisit(long sessionId, long locationId, long slotId, String slotCode,
                           String registrationNumber, Instant enteredAt, BigDecimal hourlyRate,
                           OverstayTerms overstayTerms) {
    public ParkingVisit(long sessionId, long locationId, long slotId, String slotCode,
                        String registrationNumber, Instant enteredAt, BigDecimal hourlyRate) {
        this(sessionId, locationId, slotId, slotCode, registrationNumber, enteredAt, hourlyRate, null);
    }
}
