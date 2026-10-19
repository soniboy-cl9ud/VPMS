package com.vpms.dao;

import com.vpms.config.DatabaseConfig;
import com.vpms.db.ConnectionFactory;
import com.vpms.db.DatabaseHealthCheck;
import com.vpms.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

/** Read-only Java checks against the dedicated mutating SQL fixture, never the live database. */
@EnabledIfSystemProperty(named = "vpms.overstay.tests", matches = "true")
class OverstayDatabaseIntegrationTest {
    private ConnectionFactory isolated() throws Exception {
        var factory = new ConnectionFactory(DatabaseConfig.load());
        try (var connection = factory.openConnection(); var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT @@port, @@skip_networking, "
                     + "(SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY')")) {
            assertTrue(rows.next());
            assertEquals(0, rows.getInt(1));
            assertTrue(rows.getBoolean(2));
            assertEquals(1, rows.getInt(3));
        }
        return factory;
    }

    private long session(ConnectionFactory factory, String plate) throws Exception {
        try (var connection = factory.openConnection(); var statement = connection.prepareStatement(
                "SELECT s.session_id FROM parking_session s JOIN vehicle v USING(vehicle_id) WHERE v.registration_number=?")) {
            statement.setString(1, plate);
            try (var rows = statement.executeQuery()) { assertTrue(rows.next()); return rows.getLong(1); }
        }
    }

    @Test
    void savedBillIncludesOneFineWithoutMultiplyingPaymentOrWaiverAmounts() throws Exception {
        var factory = isolated();
        assertTrue(DatabaseHealthCheck.check());
        var repository = new JdbcCheckoutRepository(factory);
        var bill = repository.billForSession(2, session(factory, "CUSTOM9001")).orElseThrow();
        assertEquals(new BigDecimal("51.00"), bill.overstayFine().amount());
        assertEquals(new BigDecimal("10.00"), bill.overstayFine().paid());
        assertEquals(new BigDecimal("20.00"), bill.overstayFine().waived());
        assertEquals(new BigDecimal("21.00"), bill.overstayFine().outstanding());
        assertEquals(bill.outstandingAmount().add(new BigDecimal("21.00")), bill.totalOutstanding());
        assertTrue(repository.billForSession(3, bill.sessionId()).isEmpty());
        assertEquals(1, repository.billsForLocation(2, 1).stream()
                .filter(value -> value.sessionId() == bill.sessionId()).count());
    }

    @Test
    void activeOverdueSlotRemainsOccupiedAndPreviewUsesSnapshottedTerms() throws Exception {
        var factory = isolated();
        var repository = new JdbcCheckoutRepository(factory);
        var slot = new JdbcParkingReadRepository(factory).slotsFor(2, 1).stream()
                .filter(value -> value.id() == 9011).findFirst().orElseThrow();
        assertTrue(slot.overdue());
        assertEquals(com.vpms.model.ParkingSlot.Availability.OCCUPIED, slot.availability());
        var actor = new JdbcUserRepository(factory).findByUsername("campus.staff").orElseThrow().user();
        var preview = new CheckoutService(new DashboardService(new JdbcParkingReadRepository(factory)), repository)
                .preview(actor, 1, 9011);
        assertEquals(12, preview.visit().overstayTerms().maximumHours());
        assertEquals(new BigDecimal("50.00"), preview.visit().overstayTerms().finePerInterval());
        assertTrue(preview.overstayIntervals() >= 36);
        assertEquals(preview.estimatedAmount().add(preview.estimatedFine()), preview.estimatedTotal());
        assertTrue(repository.activeVisit(3, 1, 9011).isEmpty());
    }
}
