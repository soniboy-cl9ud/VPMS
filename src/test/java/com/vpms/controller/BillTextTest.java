package com.vpms.controller;

import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class BillTextTest {
    @Test
    void unpaidFineKeepsCombinedStatusDueEvenWhenParkingIsPaid() {
        var fine = new OverstayFine(7, 2, new BigDecimal("100.00"), new BigDecimal("20.00"),
                new BigDecimal("30.00"), new BigDecimal("50.00"));
        var bill = bill(fine);
        assertEquals(new BigDecimal("660.00"), bill.totalCharges());
        assertEquals(new BigDecimal("50.00"), bill.totalOutstanding());
        var text = BillText.format(bill);
        assertTrue(text.contains("Overstay fine #7: INR 100.00"));
        assertTrue(text.contains("Waived: INR 30.00"));
        assertTrue(text.contains("Combined outstanding: INR 50.00"));
        assertTrue(text.contains("PAYMENT DUE"));
    }

    @Test
    void legacyBillDoesNotInventFineOrChangeParkingBalance() {
        var bill = bill(null);
        assertEquals(bill.amount(), bill.totalCharges());
        assertEquals(0, bill.totalOutstanding().signum());
        assertTrue(BillText.format(bill).contains("Overstay fine: INR 0.00"));
    }

    private ParkingBill bill(OverstayFine fine) {
        Instant entry = Instant.parse("2026-10-19T06:00:00Z");
        return new ParkingBill(8, 10, 1, 2, "Test mall", "C-01", "MH12AB1234", entry,
                entry.plusSeconds(14*3600), 14, new BigDecimal("40.00"), new BigDecimal("560.00"),
                new BigDecimal("560.00"), BigDecimal.ZERO, fine);
    }
}
