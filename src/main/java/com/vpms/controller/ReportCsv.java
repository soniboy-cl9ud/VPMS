package com.vpms.controller;

import com.vpms.model.ParkingReport;

/** UTF-8 CSV with labelled sections; protect text cells opened by spreadsheet programs. */
public final class ReportCsv {
    private ReportCsv() { }
    private static void row(StringBuilder out,Object... values) {
        for(int i=0;i<values.length;i++) {
            if(i>0)out.append(',');String text=values[i]==null?"":values[i].toString();
            if(values[i] instanceof String && text.stripLeading().matches("(?s)^[=+@-].*"))text="'"+text;
            out.append('"').append(text.replace("\"","\"\"")).append('"');
        }
        out.append("\r\n");
    }
    public static String format(ParkingReport report) {
        var out=new StringBuilder("\uFEFF");
        row(out,"VPMS report — INR; calendar dates Asia/Kolkata");
        row(out,"From",report.filter().from(),"To",report.filter().to());
        row(out,"Location ID",report.filter().locationId()==null?"All locations":report.filter().locationId());
        row(out,"Snapshot UTC",report.observedAt());
        row(out,"Period activity — each event uses its own entry/exit/issue/payment/decision date");
        row(out,"Date","Location","Entries","Exits","Occupied at day end (today: snapshot)","Parking billed INR","Fines issued INR","Receipts INR","Approved waivers INR");
        for(var value:report.days())row(out,value.day(),value.location(),value.entries(),value.exits(),value.occupiedAtEnd(),
                value.parkingBilled(),value.finesIssued(),value.receipts(),value.waivers());
        row(out,"");row(out,"Collections in selected period");
        row(out,"Location","Purpose","Method","Receipt count","Collected INR");
        for(var value:report.collections())row(out,value.location(),value.purpose(),value.method(),value.count(),value.amount());
        row(out,"");row(out,"Current occupancy and outstanding balances — all history at snapshot; independent of date filter");
        row(out,"Location","Total slots","Available","Occupied","Disabled empty","Overdue","Parking due INR","Fine due INR","Pending waiver requests");
        for(var value:report.current())row(out,value.location(),value.total(),value.available(),value.occupied(),value.disabled(),value.overdue(),
                value.parkingDue(),value.fineDue(),value.pendingWaivers());
        row(out,"Active unbilled visits and estimated overstay fines are excluded from outstanding balances. Pending waivers do not reduce debt.");
        return out.toString();
    }
}
