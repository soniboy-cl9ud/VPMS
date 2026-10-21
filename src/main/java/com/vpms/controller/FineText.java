package com.vpms.controller;

import com.vpms.model.*;

public final class FineText {
    private FineText() { }
    public static String fine(FineRecord fine) {
        return "Fine #"+fine.id()+" • "+fine.kind()+" • "+fine.plate()+" • Visit #"+fine.sessionId()+" • Slot "+fine.slotCode()
                +"\nReason: "+fine.reason()+"\nOriginal INR "+BillText.money(fine.amount())+" • Paid INR "+BillText.money(fine.paid())
                +" • Waived INR "+BillText.money(fine.waived())+" • Due INR "+BillText.money(fine.outstanding())
                +"\nIssued by "+fine.issuedBy()+" at "+BillText.time(fine.issuedAt());
    }
    public static String waiver(WaiverRecord waiver) {
        return "Request #"+waiver.id()+" • Fine #"+waiver.fineId()+" • "+waiver.plate()+" • "+waiver.status()
                +"\nRequested INR "+BillText.money(waiver.requestedAmount())+" • Current unpaid fine INR "+BillText.money(waiver.fineOutstanding())
                +"\nReason: "+waiver.requestReason()+"\nRequested by "+waiver.requestedBy()+" at "+BillText.time(waiver.requestedAt())
                +(waiver.decidedAt()==null ? "" : "\nApproved INR "+BillText.money(waiver.approvedAmount())+" • Decided by "+waiver.decidedBy()
                +" at "+BillText.time(waiver.decidedAt())+"\nDecision reason: "+waiver.decisionReason());
    }
}
