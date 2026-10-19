package com.vpms.controller;

import com.vpms.model.ParkingBill;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class BillText {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM uuuu HH:mm:ss", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Kolkata"));
    private BillText() { }
    public static String time(Instant instant) { return TIME.format(instant) + " IST"; }
    public static String money(BigDecimal amount) { return amount.setScale(2, RoundingMode.HALF_UP).toPlainString(); }

    public static String format(ParkingBill bill) {
        return "VPMS PARKING BILL #" + bill.billId()
                + "\nTotal parking charge: INR " + money(bill.amount())
                + "\nPaid: INR " + money(bill.paidAmount())
                + "\nOutstanding: INR " + money(bill.outstandingAmount())
                + "\n" + overstay(bill)
                + "\nCombined outstanding: INR " + money(bill.totalOutstanding())
                + "\nStatus (parking + overstay): " + (bill.totalOutstanding().signum() == 0 ? "PAID" : "PAYMENT DUE")
                + "\n\nLocation: " + bill.locationName()
                + "\nVehicle: " + bill.registrationNumber() + "    Slot: " + bill.slotCode()
                + "\nParking session: #" + bill.sessionId()
                + "\nEntry: " + time(bill.enteredAt()) + "\nExit: " + time(bill.exitedAt())
                + "\nBilled hours: " + bill.billedHours() + "    Rate/hour: INR " + money(bill.hourlyRate())
                + "\n\nParking and overstay are separate payment targets. Other fines are not included here.";
    }

    private static String overstay(ParkingBill bill) {
        var fine = bill.overstayFine();
        if (fine == null) return "Overstay fine: INR 0.00";
        return "Overstay fine #" + fine.fineId() + ": INR " + money(fine.amount())
                + " (" + fine.intervals() + " started extra intervals)"
                + "\nFine paid: INR " + money(fine.paid()) + "    Waived: INR " + money(fine.waived())
                + "\nFine outstanding: INR " + money(fine.outstanding());
    }
}
