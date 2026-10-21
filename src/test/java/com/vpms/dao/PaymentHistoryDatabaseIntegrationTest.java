package com.vpms.dao;

import com.vpms.config.DatabaseConfig;
import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import com.vpms.service.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="vpms.payment.tests", matches="true")
class PaymentHistoryDatabaseIntegrationTest {
    @TempDir Path journal;
    private ConnectionFactory factory;
    private final AuthenticatedUser actor=new AuthenticatedUser(2,"campus.staff","Test staff",UserRole.EMPLOYEE);
    @BeforeEach void isolatedOnly() throws Exception {
        factory=new ConnectionFactory(DatabaseConfig.load());
        assertEquals(1,number("SELECT IF(@@port=0 AND @@skip_networking=1,1,0)"));
        assertEquals(1,number("SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY'"));
    }
    private long number(String sql) throws SQLException {
        try(var connection=factory.openConnection();var statement=connection.createStatement();var rows=statement.executeQuery(sql)) {
            rows.next();return rows.getLong(1);
        }
    }
    private BigDecimal decimal(String sql) throws SQLException {
        try(var connection=factory.openConnection();var statement=connection.createStatement();var rows=statement.executeQuery(sql)) {
            rows.next();return rows.getBigDecimal(1);
        }
    }
    private long bill(long slot,String plate) throws Exception {
        var entry=new JdbcParkingWriteRepository(factory).checkIn(2,1,plate,2,slot);
        return new JdbcCheckoutRepository(factory).checkOut(2,entry.sessionId());
    }
    private PaymentDraft draft(PaymentKind kind,long target,String amount,PaymentMethod method,String reference) {
        return new PaymentDraft(UUID.randomUUID().toString(),kind,target,new BigDecimal(amount),method,reference);
    }
    private PaymentService service() { return new PaymentService(new DashboardService(new JdbcParkingReadRepository(factory)),new JdbcPaymentRepository(factory),new FilePaymentJournal(journal)); }

    @Test void partialCashThenFullPaymentAndSameRequestRetryProducePersistentReceipts() throws Exception {
        long bill=bill(9100,"PAYTEST9001"); var service=service(); var first=draft(PaymentKind.PARKING,bill,"15",PaymentMethod.CASH,null);
        var paid=service.record(actor,1,first); assertTrue(paid.receipt().isPresent());
        assertEquals(new BigDecimal("25.00"),decimal("SELECT outstanding_amount FROM v_bill_balance WHERE bill_id="+bill));
        var last=draft(PaymentKind.PARKING,bill,"25",PaymentMethod.CASH,null); long id=service.record(actor,1,last).receiptId();
        assertEquals(id,service().record(actor,1,last).receiptId());
        assertEquals(0,decimal("SELECT outstanding_amount FROM v_bill_balance WHERE bill_id="+bill).signum());
        assertEquals(2,number("SELECT COUNT(*) FROM payment WHERE bill_id="+bill));
        assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='RECORD_PAYMENT' AND entity_id="+id));
        assertTrue(service().workspace(actor,1).receipts().stream().anyMatch(value -> value.id()==id));
        assertTrue(new FilePaymentJournal(journal).load(2).isEmpty());
    }
    @Test void upiAndCardFineReceiptsLeaveParkingLedgerUnchangedAndOverpaymentIsDenied() throws Exception {
        long fine=number("SELECT f.fine_id FROM fine f JOIN parking_session s USING(session_id) JOIN vehicle v USING(vehicle_id) WHERE v.registration_number='OVERSTAY6'");
        long bill=number("SELECT b.bill_id FROM parking_bill b JOIN parking_session s USING(session_id) JOIN vehicle v USING(vehicle_id) WHERE v.registration_number='OVERSTAY6'");
        var original=decimal("SELECT outstanding_amount FROM v_bill_balance WHERE bill_id="+bill);
        service().record(actor,1,draft(PaymentKind.FINE,fine,"25",PaymentMethod.UPI,"TEST-UPI-9001"));
        service().record(actor,1,draft(PaymentKind.FINE,fine,"25",PaymentMethod.CARD,"TEST-CARD-9001"));
        assertEquals(new BigDecimal("50.00"),decimal("SELECT outstanding_amount FROM v_fine_balance WHERE fine_id="+fine));
        assertEquals(original,decimal("SELECT outstanding_amount FROM v_bill_balance WHERE bill_id="+bill));
        assertThrows(PaymentException.class,() -> service().record(actor,1,draft(PaymentKind.FINE,fine,"50.01",PaymentMethod.CASH,null)));
    }
    @Test void simultaneousSameKeyCallsReturnOneReceiptAndOneAuditEntry() throws Exception {
        long bill=bill(9101,"PAYTEST9002"); var draft=draft(PaymentKind.PARKING,bill,"40",PaymentMethod.CASH,null);
        var start=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)) {
            Callable<Long> task=() -> { start.await();return new JdbcPaymentRepository(factory).record(2,draft); };
            var first=workers.submit(task);var second=workers.submit(task);start.countDown();
            long id=first.get(15,TimeUnit.SECONDS);assertEquals(id,second.get(15,TimeUnit.SECONDS));
            assertEquals(1,number("SELECT COUNT(*) FROM payment WHERE bill_id="+bill));
            assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='RECORD_PAYMENT' AND entity_id="+id));
        }
    }
    @Test void competingDifferentKeysCannotOverpayOneBill() throws Exception {
        long bill=bill(9102,"PAYTEST9003");var start=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)) {
            Callable<Boolean> task=() -> {
                start.await();
                try { new JdbcPaymentRepository(factory).record(2,draft(PaymentKind.PARKING,bill,"30",PaymentMethod.CASH,null));return true; }
                catch(SQLException rejected) { assertEquals("45000",rejected.getSQLState());return false; }
            };
            var first=workers.submit(task);var second=workers.submit(task);start.countDown();
            assertNotEquals(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));
            assertEquals(new BigDecimal("10.00"),decimal("SELECT outstanding_amount FROM v_bill_balance WHERE bill_id="+bill));
        }
    }
    @Test void employeeCannotCollectAcrossLocationsOrReadAnotherCollectorsRetryKey() throws Exception {
        var repository=new JdbcPaymentRepository(factory);
        assertTrue(repository.targets(2,2).isEmpty()); assertTrue(repository.receipts(2,2).isEmpty());
        var rejected=assertThrows(SQLException.class,() -> repository.record(2,draft(PaymentKind.PARKING,2,"1",PaymentMethod.CASH,null)));
        assertEquals("45000",rejected.getSQLState());
        assertTrue(repository.receiptByKey(3,"seed-pay-01").isEmpty());
    }
    @Test void adminSearchReturnsAllLocationsMoneyStaffAndWaiversWithoutDuplicateVisits() throws Exception {
        var history=new VehicleHistoryService(new JdbcVehicleHistoryRepository(factory)).search(
                new AuthenticatedUser(1,"admin","Test admin",UserRole.ADMIN)," dl-01-ab-1234 ");
        assertEquals("DL01AB1234",history.plate());assertEquals(2,history.visits().size());
        assertEquals(Set.of(1L,2L),new HashSet<>(history.visits().stream().map(VehicleHistory.Visit::locationId).toList()));
        assertFalse(history.fines().isEmpty());assertFalse(history.receipts().isEmpty());assertFalse(history.waivers().isEmpty());
        assertTrue(history.visits().stream().allMatch(value -> value.enteredBy()!=null && value.exitedBy()!=null));
        var active=new JdbcVehicleHistoryRepository(factory).searchAdmin(1,"ROLLBACK9001");
        assertNull(active.visits().getFirst().exit());
        assertTrue(new JdbcVehicleHistoryRepository(factory).searchAdmin(1,"UNKNOWN9001").visits().isEmpty());
    }
    @Test void databaseRejectsEmployeesClaimingAdminAndInactiveAdminsForEveryHistoryRead() {
        var repository=new JdbcVehicleHistoryRepository(factory);
        assertThrows(SecurityException.class,() -> repository.searchAdmin(2,"DL01AB1234"));
        assertThrows(SecurityException.class,() -> repository.searchAdmin(999,"DL01AB1234"));
        var forged=new AuthenticatedUser(2,"campus.staff","Forged role",UserRole.ADMIN);
        assertThrows(SecurityException.class,() -> new VehicleHistoryService(repository).search(forged,"DL01AB1234"));
    }
}
