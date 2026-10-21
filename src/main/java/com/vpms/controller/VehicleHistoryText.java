package com.vpms.controller;

import com.vpms.model.VehicleHistory;
import com.vpms.service.BillingPolicy;
import com.vpms.service.OverstayPolicy;
import java.time.Duration;

public final class VehicleHistoryText {
    private VehicleHistoryText() { }
    public static String status(VehicleHistory history, VehicleHistory.Visit visit) {
        return visit.exit()!=null ? "CHECKED OUT" : OverstayPolicy.intervals(visit.entry(),history.observedAt(),visit.terms())>0
                ? "PARKED • OVERDUE" : "PARKED";
    }
    public static String format(VehicleHistory history, VehicleHistory.Visit visit) {
        var end=visit.exit()==null ? history.observedAt() : visit.exit();
        var duration=Duration.between(visit.entry(),end);
        StringBuilder text=new StringBuilder("VEHICLE "+history.plate()+" • VISIT #"+visit.id())
                .append("\nStatus: ").append(status(history,visit))
                .append("\nLocation: ").append(visit.locationName()).append(" (").append(visit.locationCode()).append(")")
                .append("\nAddress: ").append(visit.address()).append("\nSlot: ").append(visit.slot())
                .append("\nVehicle category: ").append(visit.category().getDisplayName())
                .append("\nEntry: ").append(BillText.time(visit.entry()))
                .append("\nExit: ").append(visit.exit()==null ? "Still parked" : BillText.time(visit.exit()))
                .append("\nDuration: ").append(duration.toHours()).append("h ").append(duration.toMinutesPart()).append("m ").append(duration.toSecondsPart()).append("s")
                .append("\nChecked in by: ").append(visit.enteredBy())
                .append("\nChecked out by: ").append(visit.exitedBy()==null ? "—" : visit.exitedBy())
                .append("\nCaptured hourly rate: INR ").append(BillText.money(visit.hourlyRate()));
        var terms=visit.terms();
        text.append("\nOverstay policy: ").append(terms==null ? "Legacy visit; exempt" : terms.maximumHours()+" hours; INR "
                +BillText.money(terms.finePerInterval())+" per started extra "+terms.intervalMinutes()+" minutes");
        if (visit.billId()==null) text.append("\n\nNot billed yet. Estimated parking: INR ")
                .append(BillText.money(BillingPolicy.estimate(visit.entry(),end,visit.hourlyRate())))
                .append("\nEstimated overstay: INR ").append(BillText.money(OverstayPolicy.estimate(visit.entry(),end,terms)));
        else text.append("\n\nParking bill #").append(visit.billId()).append(" • Billed hours: ").append(visit.billedHours())
                .append("\nParking charge: INR ").append(BillText.money(visit.parkingCharge()))
                .append(" • Paid: INR ").append(BillText.money(visit.parkingPaid())).append(" • Due: INR ").append(BillText.money(visit.parkingDue()));
        text.append("\n\nFINES");
        var fines=history.fines().stream().filter(value -> value.sessionId()==visit.id()).toList();
        if (fines.isEmpty()) text.append("\nNone recorded.");
        for (var fine:fines) text.append("\n#").append(fine.id()).append(" ").append(fine.kind()).append(" • ").append(fine.reason())
                .append("\nAmount INR ").append(BillText.money(fine.amount())).append(" • Paid INR ").append(BillText.money(fine.paid()))
                .append(" • Waived INR ").append(BillText.money(fine.waived())).append(" • Due INR ").append(BillText.money(fine.due()))
                .append("\nIssued by ").append(fine.issuedBy()).append(" at ").append(BillText.time(fine.issuedAt()));
        text.append("\n\nPAYMENT RECEIPTS");
        var receipts=history.receipts().stream().filter(value -> value.sessionId()==visit.id()).toList();
        if (receipts.isEmpty()) text.append("\nNone recorded.");
        for (var receipt:receipts) text.append("\n\n").append(ReceiptText.format(receipt.payment()));
        text.append("\n\nWAIVER HISTORY");
        var waivers=history.waivers().stream().filter(value -> value.sessionId()==visit.id()).toList();
        if (waivers.isEmpty()) text.append("\nNone recorded.");
        for (var waiver:waivers) {
            text.append("\n#").append(waiver.id()).append(" • Fine #").append(waiver.fineId()).append(" • ").append(waiver.status())
                    .append("\nRequested INR ").append(BillText.money(waiver.requested())).append(" by ").append(waiver.requestedBy())
                    .append(" at ").append(BillText.time(waiver.requestedAt())).append("\nReason: ").append(waiver.requestReason())
                    .append("\nApproved INR ").append(BillText.money(waiver.approved()));
            if (waiver.decidedAt()!=null) text.append(" by ").append(waiver.decidedBy()).append(" at ").append(BillText.time(waiver.decidedAt()))
                    .append("\nDecision: ").append(waiver.decisionReason());
        }
        return text.append("\n\nBalances and active durations as of ").append(BillText.time(history.observedAt())).toString();
    }
}
