package com.vpms.dao;

import com.vpms.config.DatabaseConfig;
import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import com.vpms.service.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="vpms.fine.tests",matches="true")
class FineDatabaseIntegrationTest {
    private ConnectionFactory factory;
    private JdbcFineRepository repository;
    private FineService service;
    private final AuthenticatedUser employee=new AuthenticatedUser(2,"campus.staff","Employee",UserRole.EMPLOYEE);
    private final AuthenticatedUser admin=new AuthenticatedUser(1,"admin","Admin",UserRole.ADMIN);
    private BigDecimal money(String value) {return new BigDecimal(value);}
    @BeforeEach void isolatedOnly() throws Exception {
        factory=new ConnectionFactory(DatabaseConfig.load());repository=new JdbcFineRepository(factory);
        assertEquals(1,number("SELECT IF(@@port=0 AND @@skip_networking=1,1,0)"));
        assertEquals(1,number("SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY'"));
        service=new FineService(new DashboardService(new JdbcParkingReadRepository(factory)),repository);
    }
    private long number(String sql) throws Exception {
        try(var connection=factory.openConnection();var statement=connection.createStatement();var rows=statement.executeQuery(sql)) {rows.next();return rows.getLong(1);}
    }
    private FineRecord fine(long id) throws Exception {return repository.fines(2,1).stream().filter(value -> value.id()==id).findFirst().orElseThrow();}
    private WaiverRecord waiver(long id) throws Exception {return repository.waivers(2,1).stream().filter(value -> value.id()==id).findFirst().orElseThrow();}
    private long issue(String amount) throws Exception {return service.issue(employee,1,1,money(amount),"Synthetic fine test").id();}
    private void pay(long fine,String amount) throws Exception {
        new JdbcPaymentRepository(factory).record(2,new PaymentDraft(UUID.randomUUID().toString(),PaymentKind.FINE,fine,money(amount),PaymentMethod.CASH,null));
    }
    @Test void issuePartialWaiverThenPayRemainingFinePreservesOriginalAndAuditTrail() throws Exception {
        long fine=issue("500");long request=service.request(employee,1,fine,money("300"),"Synthetic faded markings").id();
        service.decide(admin,1,request,true,money("200"),"Partial relief approved");
        var reduced=fine(fine);assertEquals(money("500.00"),reduced.amount());assertEquals(money("200.00"),reduced.waived());assertEquals(money("300.00"),reduced.outstanding());
        pay(fine,"300");assertEquals(0,fine(fine).outstanding().signum());assertEquals(money("300.00"),fine(fine).paid());
        assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='ISSUE_FINE' AND entity_id="+fine));
        assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='REQUEST_WAIVER' AND entity_id="+request));
        assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='DECIDE_WAIVER' AND entity_id="+request));
    }
    @Test void fullWaiverAndRejectionPersistCorrectHistoryWithoutEditingFineAmount() throws Exception {
        long fine=issue("100");long request=service.request(employee,1,fine,money("100"),"Synthetic full relief").id();
        service.decide(admin,1,request,true,money("100"),"Full relief approved");assertEquals(0,fine(fine).outstanding().signum());assertEquals(money("100.00"),fine(fine).amount());
        long other=issue("100");long rejected=service.request(employee,1,other,money("50"),"Synthetic request").id();
        service.decide(admin,1,rejected,false,BigDecimal.ZERO,"No supporting evidence");assertEquals("REJECTED",waiver(rejected).status());assertEquals(money("100.00"),fine(other).outstanding());
        assertTrue(service.decide(admin,1,rejected,false,BigDecimal.ZERO,"No supporting evidence").recovered());
        assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='DECIDE_WAIVER' AND entity_id="+rejected));
    }
    @Test void pendingRequestRecoversButPaymentCanReduceWhatMayBeApproved() throws Exception {
        long fine=issue("200");long request=service.request(employee,1,fine,money("200"),"Synthetic request").id();
        assertEquals(request,service.request(employee,1,fine,money("200"),"Synthetic request").id());
        pay(fine,"150");assertThrows(FineException.class,() -> service.decide(admin,1,request,true,money("100"),"Too much"));
        var rejected=assertThrows(SQLException.class,() -> repository.decide(1,request,true,money("100"),"Too much"));assertEquals("45000",rejected.getSQLState());
        assertEquals("PENDING",waiver(request).status());service.decide(admin,1,request,true,money("50"),"Remaining balance only");assertEquals(0,fine(fine).outstanding().signum());
    }
    @Test void currentDatabaseRolesScopeAllReadsAndRejectCrossSiteOrSelfApproval() throws Exception {
        assertTrue(repository.visits(2,2).isEmpty());assertTrue(repository.fines(2,2).isEmpty());assertTrue(repository.waivers(2,2).isEmpty());
        assertThrows(SecurityException.class,() -> service.workspace(employee,2));
        assertEquals("45000",assertThrows(SQLException.class,() -> repository.issue(3,1,money("10"),"Wrong site")).getSQLState());
        long fine=issue("100");
        assertEquals("45000",assertThrows(SQLException.class,() -> repository.request(1,fine,money("10"),"Admin cannot request")).getSQLState());
        long request=service.request(employee,1,fine,money("10"),"Employee request").id();
        assertEquals("45000",assertThrows(SQLException.class,() -> repository.decide(2,request,true,money("10"),"Employee cannot approve")).getSQLState());
        assertEquals("45000",assertThrows(SQLException.class,() -> repository.decide(1000,1000,true,money("10"),"Cannot decide own request")).getSQLState());
        assertThrows(SecurityException.class,() -> service.decide(new AuthenticatedUser(2,"staff","Forged",UserRole.ADMIN),1,request,true,money("10"),"Forged role"));
        assertEquals("45000",assertThrows(SQLException.class,() -> repository.issue(999,1,money("10"),"Inactive")).getSQLState());
    }
    @Test void simultaneousWaiverRequestsCreateOnlyOnePendingRequest() throws Exception {
        long fine=issue("100");var start=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)) {
            Callable<Boolean> first=() -> attempt(start,() -> repository.request(2,fine,money("50"),"First request"));
            Callable<Boolean> second=() -> attempt(start,() -> repository.request(4,fine,money("50"),"Second request"));
            var a=workers.submit(first);var b=workers.submit(second);start.countDown();assertNotEquals(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS));
        }
        assertEquals(1,number("SELECT COUNT(*) FROM waiver_request WHERE status='PENDING' AND fine_id="+fine));
    }
    @Test void simultaneousPaymentAndApprovalCannotOverdrawFineBalance() throws Exception {
        long fine=issue("200");long request=service.request(employee,1,fine,money("200"),"Race fixture").id();var start=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)) {
            var a=workers.submit(() -> attempt(start,() -> {repository.decide(1,request,true,money("150"),"Race approval");return 0L;}));
            var b=workers.submit(() -> attempt(start,() -> {pay(fine,"100");return 0L;}));start.countDown();assertNotEquals(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS));
        }
        var balance=fine(fine);assertTrue(balance.paid().add(balance.waived()).compareTo(balance.amount())<=0);assertTrue(balance.outstanding().signum()>=0);
    }
    private boolean attempt(CountDownLatch start,Callable<Long> write) throws Exception {
        start.await();try {write.call();return true;}catch(SQLException rejected) {assertTrue("45000".equals(rejected.getSQLState()) || rejected.getErrorCode()==1062);return false;}
    }
}
