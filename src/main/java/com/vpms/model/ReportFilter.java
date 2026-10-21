package com.vpms.model;

import java.time.*;
import java.time.temporal.ChronoUnit;

/** Inclusive India calendar dates; SQL uses an exclusive UTC upper boundary. */
public record ReportFilter(LocalDate from, LocalDate to, Long locationId) {
    public static final ZoneId ZONE=ZoneId.of("Asia/Kolkata");
    public ReportFilter {
        if(from==null || to==null || to.isBefore(from) || ChronoUnit.DAYS.between(from,to)>365)
            throw new IllegalArgumentException("Choose a valid date range of up to 366 days.");
        if(locationId!=null && locationId<=0) throw new IllegalArgumentException("Choose a parking location.");
    }
    public Instant start() {return from.atStartOfDay(ZONE).toInstant();}
    public Instant end() {return to.plusDays(1).atStartOfDay(ZONE).toInstant();}
}
