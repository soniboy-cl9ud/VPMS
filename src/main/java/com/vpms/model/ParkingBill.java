package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record ParkingBill(long billId, long sessionId, long locationId, long slotId,
                          String locationName, String slotCode, String registrationNumber,
                          Instant enteredAt, Instant exitedAt, long billedHours,
                          BigDecimal hourlyRate, BigDecimal amount, BigDecimal paidAmount,
                          BigDecimal outstandingAmount, OverstayFine overstayFine) {
    public ParkingBill(long billId, long sessionId, long locationId, long slotId,
                       String locationName, String slotCode, String registrationNumber,
                       Instant enteredAt, Instant exitedAt, long billedHours, BigDecimal hourlyRate,
                       BigDecimal amount, BigDecimal paidAmount, BigDecimal outstandingAmount) {
        this(billId, sessionId, locationId, slotId, locationName, slotCode, registrationNumber, enteredAt,
                exitedAt, billedHours, hourlyRate, amount, paidAmount, outstandingAmount, null);
    }
    public BigDecimal totalCharges() { return amount.add(overstayFine == null ? BigDecimal.ZERO : overstayFine.amount()); }
    public BigDecimal totalOutstanding() {
        return outstandingAmount.add(overstayFine == null ? BigDecimal.ZERO : overstayFine.outstanding());
    }
}
