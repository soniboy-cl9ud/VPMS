package com.vpms.model;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

public record ParkingReport(ReportFilter filter, Instant observedAt, List<Day> days,
                            List<Collection> collections,List<Current> current) {
    public ParkingReport {days=List.copyOf(days);collections=List.copyOf(collections);current=List.copyOf(current);}
    public record Day(LocalDate day,long locationId,String location,long entries,long exits,long occupiedAtEnd,
                      BigDecimal parkingBilled,BigDecimal finesIssued,BigDecimal receipts,BigDecimal waivers) { }
    public record Collection(long locationId,String location,String purpose,String method,long count,BigDecimal amount) { }
    public record Current(long locationId,String location,long total,long available,long occupied,long disabled,
                          long overdue,BigDecimal parkingDue,BigDecimal fineDue,long pendingWaivers) { }
}
