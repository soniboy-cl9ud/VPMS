package com.vpms.service;

import com.vpms.dao.*;
import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FineServiceTest {
    private final AuthenticatedUser employee=new AuthenticatedUser(2,"staff","Staff",UserRole.EMPLOYEE);
    private final AuthenticatedUser admin=new AuthenticatedUser(1,"admin","Admin",UserRole.ADMIN);
    private FineService service(Fake fake) {return new FineService(new DashboardService(fake),fake);}
    private BigDecimal money(String value) {return new BigDecimal(value);}

    @Test void issuesFineAgainstAnAccessibleVisitAndPreservesOriginalAmount() throws Exception {
        Fake fake=new Fake();var result=service(fake).issue(employee,10,44,money("500")," Blocked lane ");
        assertEquals(88,result.id());assertFalse(result.recovered());assertEquals("Blocked lane",fake.fine.reason());
        assertEquals(money("500.00"),fake.fine.amount());assertEquals(1,fake.writes);
    }
    @Test void invalidVisitMoneyAndReasonNeverWrite() {
        Fake fake=new Fake();
        assertThrows(FineException.class,() -> service(fake).issue(employee,10,999,money("50"),"Reason"));
        for(String value:List.of("0","-1","1.001","10000000000"))
            assertThrows(IllegalArgumentException.class,() -> service(fake).issue(employee,10,44,money(value),"Reason"));
        assertThrows(IllegalArgumentException.class,() -> service(fake).issue(employee,10,44,money("10")," "));
        assertThrows(IllegalArgumentException.class,() -> service(fake).issue(employee,10,44,money("10"),"x".repeat(256)));
        assertEquals(0,fake.writes);
    }
    @Test void lostFineResponseRecoversOnlyOneMatchingNewFineWithoutReplayingWrite() throws Exception {
        Fake fake=new Fake();fake.after=new SQLException("Lost response","08S01");
        var result=service(fake).issue(employee,10,44,money("100"),"Reason");
        assertTrue(result.recovered());assertEquals(1,fake.writes);
    }
    @Test void unknownFineOutcomeDoesNotReplayAndDefiniteRejectionUsesSafeMessage() {
        Fake fake=new Fake();fake.before=new SQLException("Private SQL details","08S01");
        assertSame(fake.before,assertThrows(SQLException.class,() -> service(fake).issue(employee,10,44,money("100"),"Reason")));
        assertEquals(1,fake.writes);fake.before=new SQLException("Private SQL details","45000",1644);
        var rejected=assertThrows(FineException.class,() -> service(fake).issue(employee,10,44,money("100"),"Reason"));
        assertFalse(rejected.getMessage().contains("Private SQL"));
    }
    @Test void employeeCanRequestAPartialWaiverAndIdenticalPendingRequestIsRecovered() throws Exception {
        Fake fake=new Fake();fake.seedFine();
        var result=service(fake).request(employee,10,88,money("300"),"Faded markings");
        assertEquals(99,result.id());assertEquals(money("300.00"),fake.waiver.requestedAmount());
        assertTrue(service(fake).request(employee,10,88,money("300"),"Faded markings").recovered());assertEquals(1,fake.writes);
    }
    @Test void anotherPendingRequestOrChangedPayloadIsRejected() throws Exception {
        Fake fake=new Fake();fake.seedFine();service(fake).request(employee,10,88,money("100"),"Reason");
        assertThrows(FineException.class,() -> service(fake).request(employee,10,88,money("90"),"Reason"));
        assertThrows(FineException.class,() -> service(fake).request(new AuthenticatedUser(3,"other","Other staff",UserRole.EMPLOYEE),10,88,money("100"),"Reason"));
        assertEquals(1,fake.writes);
    }
    @Test void requestCannotExceedUnpaidBalanceAndAdminCannotSubmitIt() {
        Fake fake=new Fake();fake.seedFine();
        assertThrows(FineException.class,() -> service(fake).request(employee,10,88,money("500.01"),"Reason"));
        fake.role=UserRole.ADMIN;
        assertThrows(SecurityException.class,() -> service(fake).request(admin,10,88,money("100"),"Reason"));assertEquals(0,fake.writes);
    }
    @Test void requestLostResponseRecoversExistingPendingRecord() throws Exception {
        Fake fake=new Fake();fake.seedFine();fake.after=new SQLException("Lost response","08S01");
        assertTrue(service(fake).request(employee,10,88,money("100"),"Reason").recovered());assertEquals(1,fake.writes);
    }
    @Test void adminCanPartiallyApproveAndRepeatedSameDecisionDoesNotApplyAgain() throws Exception {
        Fake fake=new Fake();fake.seedRequest();fake.role=UserRole.ADMIN;
        var result=service(fake).decide(admin,10,99,true,money("200"),"Partial relief");
        assertEquals(99,result.id());assertEquals("APPROVED",fake.waiver.status());assertEquals(money("300.00"),fake.fine.outstanding());
        assertTrue(service(fake).decide(admin,10,99,true,money("200"),"Partial relief").recovered());assertEquals(1,fake.writes);
        assertThrows(FineException.class,() -> service(fake).decide(admin,10,99,true,money("100"),"Changed"));
    }
    @Test void fullApprovalAndRejectionHaveCorrectBalances() throws Exception {
        Fake approved=new Fake();approved.seedRequest();approved.role=UserRole.ADMIN;
        service(approved).decide(admin,10,99,true,money("300"),"Full requested relief");assertEquals(money("200.00"),approved.fine.outstanding());
        Fake rejected=new Fake();rejected.seedRequest();rejected.role=UserRole.ADMIN;
        service(rejected).decide(admin,10,99,false,BigDecimal.ZERO,"Insufficient evidence");
        assertEquals("REJECTED",rejected.waiver.status());assertEquals(money("500.00"),rejected.fine.outstanding());
        assertThrows(IllegalArgumentException.class,() -> service(rejected).decide(admin,10,99,false,money("1"),"Reason"));
    }
    @Test void employeeClaimingAdminAndPromotedRequesterCannotApprove() {
        Fake fake=new Fake();fake.seedRequest();
        assertThrows(SecurityException.class,() -> service(fake).decide(new AuthenticatedUser(2,"staff","Forged",UserRole.ADMIN),10,99,true,money("100"),"Reason"));
        fake.role=UserRole.ADMIN;
        assertThrows(SecurityException.class,() -> service(fake).decide(new AuthenticatedUser(2,"staff","Promoted",UserRole.ADMIN),10,99,true,money("100"),"Reason"));assertEquals(0,fake.writes);
    }
    @Test void approvalCannotExceedRequestOrUnpaidBalanceAfterPayment() {
        Fake fake=new Fake();fake.seedRequest();fake.role=UserRole.ADMIN;
        assertThrows(FineException.class,() -> service(fake).decide(admin,10,99,true,money("301"),"Reason"));
        fake.waiver=fake.waiverWith("PENDING",BigDecimal.ZERO,null,null,new BigDecimal("50.00"));
        assertThrows(FineException.class,() -> service(fake).decide(admin,10,99,true,money("100"),"Reason"));assertEquals(0,fake.writes);
    }
    @Test void lostDecisionResponseRecoversSavedDecision() throws Exception {
        Fake fake=new Fake();fake.seedRequest();fake.role=UserRole.ADMIN;fake.after=new SQLException("Lost response","08S01");
        assertTrue(service(fake).decide(admin,10,99,true,money("100"),"Reason").recovered());assertEquals(1,fake.writes);
    }
    @Test void inactiveOrUnassignedUserCannotReadOrMutate() {
        Fake fake=new Fake();assertThrows(SecurityException.class,() -> service(fake).workspace(employee,99));
        assertThrows(SecurityException.class,() -> service(fake).issue(employee,99,44,money("100"),"Reason"));
        fake.active=false;assertThrows(SecurityException.class,() -> service(fake).workspace(employee,10));assertEquals(0,fake.writes);
    }
    private static final class Fake implements FineRepository,ParkingReadRepository {
        UserRole role=UserRole.EMPLOYEE;boolean active=true;int writes;FineRecord fine;WaiverRecord waiver;SQLException before,after;
        final Instant now=Instant.parse("2026-10-22T06:00:00Z");
        public boolean isActiveUser(long actor) {return active;}
        public List<ParkingLocation> locationsFor(long actor) {return List.of(new ParkingLocation(10,"TEST","Test mall","Address",true));}
        public List<ParkingSlot> slotsFor(long actor,long location) {return List.of();}
        public UserRole currentRole(long actor) {if(!active) throw new SecurityException();return role;}
        public List<FineVisit> visits(long actor,long location) {return List.of(new FineVisit(44,10,"MH12AB1234","C-01",now,null));}
        public List<FineRecord> fines(long actor,long location) {return fine==null ? List.of() : List.of(fine);}
        public List<WaiverRecord> waivers(long actor,long location) {return waiver==null ? List.of() : List.of(waiver);}
        void seedFine() {fine=new FineRecord(88,44,10,"MH12AB1234","C-01","MANUAL","Reason",new BigDecimal("500.00"),BigDecimal.ZERO,BigDecimal.ZERO,new BigDecimal("500.00"),2,"Staff",now);}
        void seedRequest() {seedFine();waiver=new WaiverRecord(99,88,44,10,"MH12AB1234",new BigDecimal("300.00"),"Reason",2,"Staff",now,"PENDING",BigDecimal.ZERO,null,null,null,null,fine.outstanding());}
        WaiverRecord waiverWith(String state,BigDecimal amount,Long decider,String reason,BigDecimal due) {
            return new WaiverRecord(99,88,44,10,"MH12AB1234",new BigDecimal("300.00"),"Reason",2,"Staff",now,state,amount,decider,decider==null ? null : "Admin",decider==null ? null : now,reason,due);
        }
        public long issue(long actor,long session,BigDecimal amount,String reason) throws SQLException {
            writes++;if(before!=null) throw before;fine=new FineRecord(88,44,10,"MH12AB1234","C-01","MANUAL",reason,amount,BigDecimal.ZERO,BigDecimal.ZERO,amount,actor,"Staff",now);
            if(after!=null) throw after;return 88;
        }
        public long request(long actor,long id,BigDecimal amount,String reason) throws SQLException {
            writes++;if(before!=null) throw before;waiver=new WaiverRecord(99,88,44,10,"MH12AB1234",amount,reason,actor,"Staff",now,"PENDING",BigDecimal.ZERO,null,null,null,null,fine.outstanding());
            if(after!=null) throw after;return 99;
        }
        public void decide(long actor,long id,boolean approve,BigDecimal amount,String reason) throws SQLException {
            writes++;if(before!=null) throw before;
            fine=new FineRecord(fine.id(),fine.sessionId(),fine.locationId(),fine.plate(),fine.slotCode(),fine.kind(),fine.reason(),fine.amount(),fine.paid(),fine.waived().add(amount),fine.outstanding().subtract(amount),fine.issuedById(),fine.issuedBy(),fine.issuedAt());
            waiver=waiverWith(approve ? "APPROVED" : "REJECTED",amount,actor,reason,fine.outstanding());if(after!=null) throw after;
        }
    }
}
