package com.vpms.service;

import com.vpms.dao.*;
import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PaymentServiceTest {
    private final AuthenticatedUser actor=new AuthenticatedUser(2,"staff","Test staff",UserRole.EMPLOYEE);
    private PaymentService service(Fake fake) { return new PaymentService(new DashboardService(fake),fake,fake); }
    private PaymentDraft draft(String amount) { return new PaymentDraft(UUID.randomUUID().toString(),PaymentKind.PARKING,44,
            new BigDecimal(amount),PaymentMethod.CASH,null); }

    @Test void partialPaymentUpdatesDueAndFullPaymentCanBeRecoveredAfterBalanceIsZero() throws Exception {
        Fake fake=new Fake(); var first=draft("30.00");
        assertEquals(88,service(fake).record(actor,10,first).receiptId());
        assertEquals(new BigDecimal("70.00"),fake.due);
        var second=draft("70.00"); service(fake).record(actor,10,second);
        assertEquals(0,fake.due.signum());
        assertTrue(service(fake).record(actor,10,second).recovered());
        assertEquals(2,fake.writes);
    }
    @Test void overpaymentIsRejectedBeforeAnyWriteOrRecoveryRecord() {
        Fake fake=new Fake(); assertThrows(PaymentException.class,() -> service(fake).record(actor,10,draft("100.01")));
        assertEquals(0,fake.writes); assertNull(fake.pending);
    }
    @Test void unknownNetworkOutcomeKeepsOriginalPayloadAndKeyForRetry() throws Exception {
        Fake fake=new Fake(); var draft=draft("20");
        fake.before=new SQLException("Synthetic network interruption","08S01");
        assertThrows(SQLException.class,() -> service(fake).record(actor,10,draft));
        assertEquals(draft,fake.pending.draft());
        assertThrows(PaymentException.class,() -> service(fake).record(actor,10,draft("20")));
        fake.before=null;
        assertFalse(service(fake).record(actor,10,draft).recovered());
        assertNull(fake.pending); assertEquals(new BigDecimal("80.00"),fake.due);
    }
    @Test void lostCommitResponseFindsExistingReceiptWithoutSecondTender() throws Exception {
        Fake fake=new Fake(); fake.after=new SQLException("Synthetic lost response","08S01");
        var result=service(fake).record(actor,10,draft("100"));
        assertTrue(result.recovered()); assertEquals(1,fake.writes); assertNull(fake.pending);
    }
    @Test void lostResponseAndFailedLookupCanBeRecoveredByAnotherServiceInstance() throws Exception {
        Fake fake=new Fake(); var draft=draft("100");
        fake.after=new SQLException("Synthetic lost response","08S01"); fake.failReadsAfterCommit=true;
        assertThrows(SQLException.class,() -> service(fake).record(actor,10,draft));
        assertNotNull(fake.pending); fake.failReadsAfterCommit=false;
        assertTrue(service(fake).record(actor,10,fake.pending.draft()).recovered());
        assertEquals(1,fake.writes); assertNull(fake.pending);
    }
    @Test void confirmedWriteStaysConfirmedWhenReceiptReadOrJournalCleanupFails() throws Exception {
        Fake fake=new Fake(); fake.failReadsAfterCommit=true; fake.failClear=true;
        var result=service(fake).record(actor,10,draft("10"));
        assertEquals(88,result.receiptId()); assertTrue(result.receipt().isEmpty());
        assertTrue(result.journalCleanupRequired()); assertNotNull(fake.pending); assertEquals(1,fake.writes);
    }
    @Test void definiteProcedureRejectionClearsPendingAndDoesNotShowPrivateDetails() {
        Fake fake=new Fake(); fake.before=new SQLException("Synthetic private SQL details","45000",1644);
        var failure=assertThrows(PaymentException.class,() -> service(fake).record(actor,10,draft("10")));
        assertFalse(failure.getMessage().contains("private SQL")); assertNull(fake.pending);
    }
    @Test void cannotWriteIfDurableRecoverySaveFails() {
        Fake fake=new Fake(); fake.failSave=true;
        assertThrows(IOException.class,() -> service(fake).record(actor,10,draft("10")));
        assertEquals(0,fake.writes);
    }
    @Test void inactiveAndUnassignedActorsCannotReadOrCollect() {
        Fake fake=new Fake();
        assertThrows(SecurityException.class,() -> service(fake).workspace(actor,99));
        assertThrows(SecurityException.class,() -> service(fake).record(actor,99,draft("10")));
        fake.active=false;
        assertThrows(SecurityException.class,() -> service(fake).record(actor,10,draft("10")));
        assertEquals(0,fake.writes);
    }
    @Test void paymentKeyCannotBeReusedForChangedAmountOrReference() throws Exception {
        Fake fake=new Fake(); var original=draft("10"); service(fake).record(actor,10,original);
        var changed=new PaymentDraft(original.requestKey(),original.kind(),original.targetId(),new BigDecimal("20"),PaymentMethod.CASH,null);
        assertThrows(PaymentException.class,() -> service(fake).record(actor,10,changed));
        assertEquals(1,fake.writes);
    }
    @Test void validatesMoneyAndReferencesAndNormalizesPayload() {
        assertThrows(IllegalArgumentException.class,() -> draft("0"));
        assertThrows(IllegalArgumentException.class,() -> draft("-1"));
        assertThrows(IllegalArgumentException.class,() -> draft("1.001"));
        assertThrows(IllegalArgumentException.class,() -> draft("10000000000.00"));
        for (var method:List.of(PaymentMethod.UPI,PaymentMethod.CARD))
            assertThrows(IllegalArgumentException.class,() -> new PaymentDraft(UUID.randomUUID().toString(),PaymentKind.FINE,3,BigDecimal.ONE,method," "));
        var normalized=new PaymentDraft(UUID.randomUUID().toString(),PaymentKind.FINE,3,BigDecimal.ONE,PaymentMethod.UPI,"  TEST-REF  ");
        assertEquals("TEST-REF",normalized.reference()); assertEquals(new BigDecimal("1.00"),normalized.amount());
    }
    private static final class Fake implements PaymentRepository,ParkingReadRepository,PaymentJournal {
        boolean active=true,failSave,failClear,failReadsAfterCommit;
        BigDecimal due=new BigDecimal("100.00"); int writes; PendingPayment pending;
        SQLException before,after; Map<String,PaymentReceipt> saved=new HashMap<>();
        public boolean isActiveUser(long actor) { return active; }
        public List<ParkingLocation> locationsFor(long actor) { return List.of(new ParkingLocation(10,"TEST","Test mall","Test address",true)); }
        public List<ParkingSlot> slotsFor(long actor,long location) { return List.of(); }
        PaymentTarget target() { return new PaymentTarget(PaymentKind.PARKING,44,10,22,"MH12AB1234","Parking",new BigDecimal("100.00"),new BigDecimal("100.00").subtract(due),BigDecimal.ZERO,due); }
        public List<PaymentTarget> targets(long actor,long location) { return List.of(target()); }
        public Optional<PaymentTarget> target(long actor,long location,PaymentKind kind,long id) { return Optional.of(target()); }
        public List<PaymentReceipt> receipts(long actor,long location) { return List.copyOf(saved.values()); }
        public Optional<PaymentReceipt> receiptByKey(long actor,String key) throws SQLException {
            if (failReadsAfterCommit && !saved.isEmpty()) throw new SQLException("Synthetic read failure","08S01");
            return Optional.ofNullable(saved.get(key));
        }
        public long record(long actor,PaymentDraft draft) throws SQLException {
            writes++; if (before!=null) throw before;
            var receipt=new PaymentReceipt(88, draft.kind(),draft.targetId(),10,"Test mall","MH12AB1234",draft.amount(),draft.method(),
                    draft.reference(),draft.requestKey(),actor,"Test staff",Instant.parse("2026-10-21T06:00:00Z"));
            saved.put(draft.requestKey(),receipt); due=due.subtract(draft.amount());
            if (after!=null) throw after; return receipt.id();
        }
        public Optional<PendingPayment> load(long actor) { return Optional.ofNullable(pending); }
        public void save(PendingPayment payment) throws IOException { if (failSave) throw new IOException("Synthetic full disk"); pending=payment; }
        public void clear(long actor,String key) throws IOException { if (failClear) throw new IOException("Synthetic full disk"); pending=null; }
    }
}
