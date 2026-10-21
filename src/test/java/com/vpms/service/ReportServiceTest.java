package com.vpms.service;

import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class ReportServiceTest {
    private final AuthenticatedUser admin=new AuthenticatedUser(1,"admin","Admin",UserRole.ADMIN);
    private final Clock clock=Clock.fixed(Instant.parse("2026-10-22T12:00:00Z"),ZoneOffset.UTC);
    @Test void inclusiveIndiaDatesBecomeHalfOpenUtcBoundaries() {
        var filter=new ReportFilter(LocalDate.of(2026,10,17),LocalDate.of(2026,10,18),1L);
        assertEquals(Instant.parse("2026-10-16T18:30:00Z"),filter.start());assertEquals(Instant.parse("2026-10-18T18:30:00Z"),filter.end());
    }
    @Test void invalidRangesCannotCreateAReportFilter() {
        assertThrows(IllegalArgumentException.class,() -> new ReportFilter(null,LocalDate.now(),null));
        assertThrows(IllegalArgumentException.class,() -> new ReportFilter(LocalDate.of(2026,10,18),LocalDate.of(2026,10,17),null));
        assertThrows(IllegalArgumentException.class,() -> new ReportFilter(LocalDate.of(2025,1,1),LocalDate.of(2026,1,2),null));
        assertThrows(IllegalArgumentException.class,() -> new ReportFilter(LocalDate.of(2026,10,17),LocalDate.of(2026,10,18),0L));
    }
    @Test void employeeAndFutureDatesAreRejectedBeforeRepositoryAccess() {
        var calls=new AtomicInteger();var service=new ReportService((actor,filter) -> {calls.incrementAndGet();return null;},clock);
        var employee=new AuthenticatedUser(2,"staff","Staff",UserRole.EMPLOYEE);
        var filter=new ReportFilter(LocalDate.of(2026,10,17),LocalDate.of(2026,10,18),null);
        assertThrows(SecurityException.class,() -> service.load(employee,filter));
        assertThrows(IllegalArgumentException.class,() -> service.load(admin,new ReportFilter(filter.from(),LocalDate.of(2026,10,23),null)));
        assertEquals(0,calls.get());
    }
    @Test void adminIdentityAndFilterArePassedWithoutChangingThePeriod() throws Exception {
        var filter=new ReportFilter(LocalDate.of(2026,10,17),LocalDate.of(2026,10,18),null);
        var expected=new ParkingReport(filter,clock.instant(),List.of(),List.of(),List.of());
        var service=new ReportService((actor,received) -> {assertEquals(1,actor);assertSame(filter,received);return expected;},clock);
        assertSame(expected,service.load(admin,filter));
    }
}
