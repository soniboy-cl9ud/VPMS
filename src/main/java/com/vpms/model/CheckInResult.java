package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record CheckInResult(long sessionId, long locationId, long slotId, String registrationNumber,
                            String slotCode, Instant enteredAt, BigDecimal outstandingFines) { }
