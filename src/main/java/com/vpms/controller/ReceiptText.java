package com.vpms.controller;

import com.vpms.model.PaymentReceipt;

public final class ReceiptText {
    private ReceiptText() { }
    public static String format(PaymentReceipt receipt) {
        return "VPMS PAYMENT RECEIPT #" + receipt.id()
                + "\nRecorded amount: INR " + BillText.money(receipt.amount())
                + "\nPurpose: " + receipt.kind() + " #" + receipt.targetId()
                + "\nVehicle: " + receipt.plate() + "\nLocation: " + receipt.locationName()
                + "\nMethod: " + receipt.method() + "\nReference: " + (receipt.reference()==null ? "—" : receipt.reference())
                + "\nCollected by: " + receipt.collectedBy() + "\nRecorded at: " + BillText.time(receipt.paidAt())
                + "\nRequest identifier: " + receipt.requestKey()
                + "\n\nManual payment record. UPI/card payments are confirmed outside VPMS.";
    }
}
