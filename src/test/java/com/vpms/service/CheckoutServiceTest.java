package com.vpms.service;

import com.vpms.dao.*;
import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CheckoutServiceTest {
    private final AuthenticatedUser actor = new AuthenticatedUser(2, "staff", "Synthetic staff", UserRole.EMPLOYEE);
    private CheckoutService service(Fake fake) { return new CheckoutService(new DashboardService(fake), fake); }

    @Test
    void previewUsesServerClockAndCapturedRateWithoutWriting() throws Exception {
        Fake fake = new Fake();
        var preview = service(fake).preview(actor, 10, 101);
        assertEquals("MH12AB1234", preview.visit().registrationNumber());
        assertEquals(2, preview.billedHours());
        assertEquals(new BigDecimal("80.00"), preview.estimatedAmount());
        assertEquals(0, fake.writes);
    }

    @Test
    void confirmationReturnsSavedBillAndOutstandingAmount() throws Exception {
        Fake fake = new Fake();
        var result = service(fake).checkout(actor, 10, 101, 44);
        assertEquals(88, result.billId());
        assertEquals(44, result.sessionId());
        assertEquals(new BigDecimal("80.00"), result.bill().orElseThrow().outstandingAmount());
        assertEquals(BigDecimal.ZERO, result.bill().orElseThrow().paidAmount());
        assertFalse(result.recoveredExistingBill());
        assertEquals(1, fake.writes);
        assertEquals(2, fake.lastActor);
    }

    @Test
    void overduePreviewAddsFineToNormalParkingWithoutSavingAnyCharge() throws Exception {
        Fake fake = new Fake();
        fake.terms = new OverstayTerms(12, 60, new BigDecimal("50.00"));
        fake.seconds = 13*3600+1;
        var preview = service(fake).preview(actor, 10, 101);
        assertEquals(2, preview.overstayIntervals());
        assertEquals(new BigDecimal("100.00"), preview.estimatedFine());
        assertEquals(new BigDecimal("560.00"), preview.estimatedAmount());
        assertEquals(new BigDecimal("660.00"), preview.estimatedTotal());
        assertEquals(0, fake.writes);
    }

    @Test
    void unassignedLocationAndInactiveActorCannotCheckoutOrReadBills() {
        Fake fake = new Fake();
        assertThrows(SecurityException.class, () -> service(fake).checkout(actor, 99, 101, 44));
        assertThrows(SecurityException.class, () -> service(fake).bills(actor, 99));
        fake.userActive = false;
        assertThrows(SecurityException.class, () -> service(fake).preview(actor, 10, 101));
        assertEquals(0, fake.writes);
    }

    @Test
    void changedVehicleCannotBeCheckedOutByStaleConfirmation() {
        Fake fake = new Fake();
        fake.activeSession = 45;
        assertThrows(CheckoutException.class, () -> service(fake).checkout(actor, 10, 101, 44));
        assertEquals(0, fake.writes);
    }

    @Test
    void repeatedConfirmationRecoversSameBillWithoutSecondWrite() throws Exception {
        Fake fake = new Fake();
        service(fake).checkout(actor, 10, 101, 44);
        var repeated = service(fake).checkout(actor, 10, 101, 44);
        assertEquals(88, repeated.billId());
        assertTrue(repeated.recoveredExistingBill());
        assertEquals(1, fake.writes);
    }

    @Test
    void lostCommitResponseCanBeRecoveredByReadingTheExistingBill() throws Exception {
        Fake fake = new Fake();
        fake.failureAfterCommit = new SQLException("Synthetic lost response", "08S01");
        var result = service(fake).checkout(actor, 10, 101, 44);
        assertTrue(result.recoveredExistingBill());
        assertEquals(1, fake.writes);
    }

    @Test
    void confirmedCheckoutRemainsSuccessfulIfBillDetailReadFails() throws Exception {
        Fake fake = new Fake();
        fake.failDetailAfterCommit = true;
        var result = service(fake).checkout(actor, 10, 101, 44);
        assertEquals(88, result.billId());
        assertTrue(result.bill().isEmpty());
        assertEquals(1, fake.writes);
    }

    @Test
    void rejectedCheckoutUsesSafeMessageAndDoesNotInventABill() {
        Fake fake = new Fake();
        fake.failureBeforeCommit = new SQLException("Synthetic private JDBC details", "45000", 1644);
        var failure = assertThrows(CheckoutException.class, () -> service(fake).checkout(actor, 10, 101, 44));
        assertFalse(failure.getMessage().contains("private JDBC"));
        assertNull(fake.bill);
    }

    @Test
    void unresolvedNetworkFailureRemainsAmbiguousRatherThanBeingReplayed() {
        Fake fake = new Fake();
        fake.failureBeforeCommit = new SQLException("Synthetic network failure", "08S01");
        assertSame(fake.failureBeforeCommit, assertThrows(SQLException.class,
                () -> service(fake).checkout(actor, 10, 101, 44)));
        assertEquals(1, fake.writes);
    }

    @Test
    void inactiveParkingLocationStillAllowsExistingVehicleToLeave() throws Exception {
        Fake fake = new Fake();
        fake.locationActive = false;
        assertEquals(88, service(fake).checkout(actor, 10, 101, 44).billId());
    }

    @Test
    void recoveryDoesNotReturnBillFromAnotherSlot() {
        Fake fake = new Fake();
        fake.activeSession = 0;
        fake.bill = fake.makeBill(999);
        assertThrows(CheckoutException.class, () -> service(fake).checkout(actor, 10, 101, 44));
        assertEquals(0, fake.writes);
    }

    @Test
    void missingSessionRequiresAReviewAndBillListRetainsSavedCharges() throws Exception {
        Fake fake = new Fake();
        assertThrows(CheckoutException.class, () -> service(fake).checkout(actor, 10, 101, 0));
        assertEquals(0, fake.writes);
        service(fake).checkout(actor, 10, 101, 44);
        assertEquals(1, service(fake).bills(actor, 10).size());
    }

    private static final class Fake implements CheckoutRepository, ParkingReadRepository {
        boolean userActive = true, locationActive = true, failDetailAfterCommit;
        long activeSession = 44, lastActor;
        int writes;
        long seconds = 3600;
        OverstayTerms terms;
        ParkingBill bill;
        SQLException failureBeforeCommit, failureAfterCommit;
        final Instant entry = Instant.parse("2026-10-19T06:00:00Z");
        public boolean isActiveUser(long userId) { return userActive; }
        public List<ParkingLocation> locationsFor(long userId) {
            return List.of(new ParkingLocation(10, "TEST", "Synthetic location", "Test address", locationActive));
        }
        public List<ParkingSlot> slotsFor(long userId, long locationId) { return List.of(); }
        public Optional<VisitSnapshot> activeVisit(long user, long location, long slot) {
            return activeSession == 0 ? Optional.empty() : Optional.of(new VisitSnapshot(new ParkingVisit(activeSession,
                    10, 101, "C-01", "MH12AB1234", entry, new BigDecimal("40.00"), terms), entry.plusSeconds(seconds).plusNanos(1000)));
        }
        public Optional<ParkingBill> billForSession(long user, long session) throws SQLException {
            if (failDetailAfterCommit && bill != null) throw new SQLException("Synthetic detail failure", "08S01");
            return Optional.ofNullable(bill);
        }
        public List<ParkingBill> billsForLocation(long user, long location) { return bill == null ? List.of() : List.of(bill); }
        public long checkOut(long user, long session) throws SQLException {
            writes++; lastActor = user;
            assertEquals(44, session);
            if (failureBeforeCommit != null) throw failureBeforeCommit;
            bill = makeBill(101); activeSession = 0;
            if (failureAfterCommit != null) throw failureAfterCommit;
            return 88;
        }
        ParkingBill makeBill(long slot) {
            return new ParkingBill(88, 44, 10, slot, "Synthetic location", "C-01", "MH12AB1234", entry,
                    entry.plusSeconds(5400), 2, new BigDecimal("40.00"), new BigDecimal("80.00"),
                    BigDecimal.ZERO, new BigDecimal("80.00"));
        }
    }
}
