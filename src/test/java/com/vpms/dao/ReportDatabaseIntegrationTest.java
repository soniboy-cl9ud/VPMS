package com.vpms.dao;

import com.vpms.config.DatabaseConfig;
import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="vpms.report.tests",matches="true")
class ReportDatabaseIntegrationTest {
    private ConnectionFactory factory;private JdbcReportRepository repository;
    private ReportFilter filter(Long site){return new ReportFilter(LocalDate.of(2026,10,17),LocalDate.of(2026,10,18),site);}
    @BeforeEach void isolatedOnly() throws Exception {
        factory=new ConnectionFactory(DatabaseConfig.load());repository=new JdbcReportRepository(factory);
        assertEquals(1,number("SELECT IF(@@port=0 AND @@skip_networking=1,1,0)"));
        assertEquals(1,number("SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY'"));
    }
    private long number(String sql) throws Exception {
        try(var connection=factory.openConnection();var statement=connection.createStatement();var rows=statement.executeQuery(sql)){rows.next();return rows.getLong(1);}
    }
    private void money(String expected,BigDecimal actual){assertEquals(0,new BigDecimal(expected).compareTo(actual));}
    @Test void midnightBoundariesAndOccupancyUseIndiaCalendarDays() throws Exception {
        var report=repository.report(1,filter(9800L));assertEquals(2,report.days().size());
        var first=report.days().getFirst();assertEquals(1,first.entries());assertEquals(0,first.exits());assertEquals(2,first.occupiedAtEnd());
        var second=report.days().getLast();assertEquals(1,second.entries());assertEquals(2,second.exits());assertEquals(1,second.occupiedAtEnd());
        money("100",first.parkingBilled());money("200",second.parkingBilled());money("70",first.receipts());money("130",second.receipts());
    }
    @Test void chargesPaymentsWaiversAndCurrentDebtReconcileWithoutJoinMultiplication() throws Exception {
        var report=repository.report(1,filter(9800L));var first=report.days().getFirst();var second=report.days().getLast();
        money("150",first.finesIssued());money("300",second.finesIssued());money("0",first.waivers());money("50",second.waivers());
        BigDecimal billed=first.parkingBilled().add(second.parkingBilled()),fines=first.finesIssued().add(second.finesIssued());
        BigDecimal receipts=report.collections().stream().map(ParkingReport.Collection::amount).reduce(BigDecimal.ZERO,BigDecimal::add);money("200",receipts);
        var current=report.current().getFirst();money("150",current.parkingDue());money("350",current.fineDue());assertEquals(1,current.pendingWaivers());
        assertEquals(0,billed.add(fines).subtract(receipts).subtract(second.waivers()).compareTo(current.parkingDue().add(current.fineDue())));
        assertEquals(4,current.total());assertEquals(2,current.available());assertEquals(1,current.occupied());assertEquals(1,current.disabled());assertEquals(1,current.overdue());
    }
    @Test void currentBalancesIgnoreDateRangeAndAllSitesIncludeTheSameSiteTotals() throws Exception {
        var site=repository.report(1,filter(9800L));
        var empty=repository.report(1,new ReportFilter(LocalDate.of(2026,1,1),LocalDate.of(2026,1,1),9800L));
        assertEquals(site.current(),empty.current());money("0",empty.days().getFirst().receipts());
        var all=repository.report(1,filter(null));assertEquals(site.days(),all.days().stream().filter(day -> day.locationId()==9800).toList());
        assertEquals(2,all.days().stream().filter(day -> day.locationId()==9801).count());
    }
    @Test void reportIsReadOnlyAndActualDatabaseRoleRejectsEmployeeOrInactiveAdmin() throws Exception {
        long sessions=number("SELECT COUNT(*) FROM parking_session"),audit=number("SELECT COUNT(*) FROM audit_log");
        assertThrows(SecurityException.class,() -> repository.report(2,filter(null)));
        assertThrows(SecurityException.class,() -> repository.report(999,filter(null)));
        assertThrows(IllegalArgumentException.class,() -> repository.report(1,filter(999999L)));
        repository.report(1,filter(9800L));assertEquals(sessions,number("SELECT COUNT(*) FROM parking_session"));assertEquals(audit,number("SELECT COUNT(*) FROM audit_log"));
    }
}
