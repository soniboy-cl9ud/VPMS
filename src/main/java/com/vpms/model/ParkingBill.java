package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record ParkingBill(long billId, long sessionId, long locationId, long slotId,
                          String locationName, String slotCode, String registrationNumber,
                          Instant enteredAt, Instant exitedAt, long billedHours,
                          BigDecimal hourlyRate, BigDecimal amount, BigDecimal paidAmount,
                          BigDecimal outstandingAmount) { }
