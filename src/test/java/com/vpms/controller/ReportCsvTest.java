package com.vpms.controller;

import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ReportCsvTest {
    @Test void exportKeepsLedgerSectionsSeparateAndQuotesSpreadsheetText() {
        var date=LocalDate.of(2026,10,17);var zero=BigDecimal.ZERO;
        var report=new ParkingReport(new ReportFilter(date,date,null),Instant.parse("2026-10-22T00:00:00Z"),
                List.of(new ParkingReport.Day(date,1,"=SUM(1,2)\"\nTest",1,0,1,new BigDecimal("100.00"),zero,new BigDecimal("40.00"),zero)),
                List.of(new ParkingReport.Collection(1,"Site","PARKING","CASH",1,new BigDecimal("40.00"))),
                List.of(new ParkingReport.Current(1,"Site",70,45,20,5,2,new BigDecimal("60.00"),zero,1)));
        String csv=ReportCsv.format(report);
        assertTrue(csv.startsWith("\uFEFF"));assertTrue(csv.contains("\"'=SUM(1,2)\"\"\nTest\""));
        assertTrue(csv.contains("Collections in selected period"));assertTrue(csv.contains("independent of date filter"));
        assertTrue(csv.contains("\"100.00\""));assertTrue(csv.contains("\"40.00\""));assertTrue(csv.contains("\"60.00\""));
    }
}
