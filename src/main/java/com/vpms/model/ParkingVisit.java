package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record ParkingVisit(long sessionId, long locationId, long slotId, String slotCode,
                           String registrationNumber, Instant enteredAt, BigDecimal hourlyRate) { }
