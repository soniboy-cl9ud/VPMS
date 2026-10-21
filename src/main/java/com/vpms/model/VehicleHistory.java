package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Admin report from one consistent read-only database snapshot. */
public record VehicleHistory(String plate, Instant observedAt, List<Visit> visits,
                             List<Fine> fines, List<Receipt> receipts, List<Waiver> waivers) {
    public VehicleHistory {
        visits=List.copyOf(visits); fines=List.copyOf(fines); receipts=List.copyOf(receipts); waivers=List.copyOf(waivers);
    }
    public record Visit(long id, long locationId, String locationName, String locationCode, String address,
                        String slot, VehicleCategory category, Instant entry, Instant exit,
                        BigDecimal hourlyRate, String enteredBy, String exitedBy, OverstayTerms terms,
                        Long billId, long billedHours, BigDecimal parkingCharge, BigDecimal parkingPaid,
                        BigDecimal parkingDue) { }
    public record Fine(long id, long sessionId, String kind, String reason, BigDecimal amount,
                       BigDecimal paid, BigDecimal waived, BigDecimal due, String issuedBy, Instant issuedAt) { }
    public record Receipt(long sessionId, PaymentReceipt payment) { }
    public record Waiver(long id, long sessionId, long fineId, String status, BigDecimal requested,
                         BigDecimal approved, String requestReason, String requestedBy, Instant requestedAt,
                         String decisionReason, String decidedBy, Instant decidedAt) { }
}
