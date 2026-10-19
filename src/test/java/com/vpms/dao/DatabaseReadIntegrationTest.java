package com.vpms.dao;

import com.vpms.config.DatabaseConfig;
import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import com.vpms.service.DashboardService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in checks using the seeded accounts; rejection tests verify no history is changed. */
@EnabledIfSystemProperty(named = "vpms.db.tests", matches = "true")
class DatabaseReadIntegrationTest {
    @Test
    void procedureRejectsCrossSiteEntryBeforeChangingHistory() throws Exception {
        var connections = new ConnectionFactory(DatabaseConfig.load());
        var campus = new JdbcUserRepository(connections).findByUsername("campus.staff").orElseThrow().user();
        long sessionsBefore, auditBefore;
        try (var connection = connections.openConnection();
             var statement = connection.prepareStatement(
                     "SELECT (SELECT COUNT(*) FROM parking_session), (SELECT COUNT(*) FROM audit_log)");
             var rows = statement.executeQuery()) {
            rows.next(); sessionsBefore = rows.getLong(1); auditBefore = rows.getLong(2);
        }
        var failure = assertThrows(java.sql.SQLException.class,
                () -> new JdbcParkingWriteRepository(connections).checkIn(campus.id(), 2, "TESTAUTH9001", 1, 5));
        assertEquals("45000", failure.getSQLState());
        try (var connection = connections.openConnection();
             var statement = connection.prepareStatement(
                     "SELECT (SELECT COUNT(*) FROM parking_session), (SELECT COUNT(*) FROM audit_log)");
             var rows = statement.executeQuery()) {
            rows.next(); assertEquals(sessionsBefore, rows.getLong(1)); assertEquals(auditBefore, rows.getLong(2));
        }
    }

    @Test
    void seededRolesAndLocationRestrictionsAreAppliedByMysql() throws Exception {
        var connections = new ConnectionFactory(DatabaseConfig.load());
        var users = new JdbcUserRepository(connections);
        var admin = users.findByUsername("admin").orElseThrow().user();
        var campus = users.findByUsername("campus.staff").orElseThrow().user();
        var market = users.findByUsername("market.staff").orElseThrow().user();
        var dashboard = new DashboardService(new JdbcParkingReadRepository(connections));
        assertTrue(dashboard.locations(admin).size() >= 2);
        assertEquals(java.util.List.of("CAMPUS"), dashboard.locations(campus).stream().map(ParkingLocation::code).toList());
        assertEquals(java.util.List.of("MARKET"), dashboard.locations(market).stream().map(ParkingLocation::code).toList());
        long campusId = dashboard.locations(campus).getFirst().id();
        long marketId = dashboard.locations(market).getFirst().id();
        assertTrue(dashboard.slots(campus, campusId).size() >= 4);
        assertTrue(dashboard.slots(market, marketId).size() >= 4);
        // Occupancy changes during real use; the role checks must not require exact seed occupancy.
        assertThrows(SecurityException.class, () -> dashboard.slots(campus, marketId));
        var claimedAdmin = new AuthenticatedUser(campus.id(), campus.username(), campus.displayName(), UserRole.ADMIN);
        assertThrows(SecurityException.class, () -> dashboard.slots(claimedAdmin, marketId));
        assertTrue(new JdbcParkingReadRepository(connections).slotsFor(campus.id(), marketId).isEmpty());
        assertTrue(users.findByUsername("' OR '1'='1").isEmpty());
        var writes = new JdbcParkingWriteRepository(connections);
        assertTrue(writes.outstandingFines(campus.id(), "DL01AB1234").signum() > 0);
        assertEquals(0, writes.outstandingFines(campus.id(), "NEWPLATE9001").signum());
    }

    @Test
    void checkoutReadsAndRecoveryAreLocationScopedWithoutChangingSeedBill() throws Exception {
        var connections = new ConnectionFactory(DatabaseConfig.load());
        var users = new JdbcUserRepository(connections);
        var campus = users.findByUsername("campus.staff").orElseThrow().user();
        var market = users.findByUsername("market.staff").orElseThrow().user();
        var repository = new JdbcCheckoutRepository(connections);
        var bill = repository.billForSession(campus.id(), 1).orElseThrow();
        assertEquals(new java.math.BigDecimal("80.00"), bill.amount());
        assertEquals(new java.math.BigDecimal("80.00"), bill.paidAmount());
        assertEquals(0, bill.outstandingAmount().signum());
        assertEquals(2, bill.billedHours());
        assertTrue(repository.billForSession(market.id(), 1).isEmpty());
        assertTrue(repository.billForSession(campus.id(), 2).isEmpty());
        assertTrue(repository.activeVisit(campus.id(), 2, 5).isEmpty());
        assertTrue(repository.billsForLocation(campus.id(), 2).isEmpty());
        assertTrue(repository.billsForLocation(campus.id(), 1).stream().anyMatch(value -> value.billId() == bill.billId()));
        var service = new com.vpms.service.CheckoutService(
                new DashboardService(new JdbcParkingReadRepository(connections)), repository);
        // The known closed seed visit must be recovered rather than checked out a second time.
        var recovered = service.checkout(campus, bill.locationId(), bill.slotId(), bill.sessionId());
        assertEquals(bill.billId(), recovered.billId());
        assertTrue(recovered.recoveredExistingBill());
    }

    @Test
    void checkoutCallRejectsUnassignedActorWithoutAddingBillOrAudit() throws Exception {
        var connections = new ConnectionFactory(DatabaseConfig.load());
        var campus = new JdbcUserRepository(connections).findByUsername("campus.staff").orElseThrow().user();
        long billsBefore, auditBefore;
        try (var connection = connections.openConnection();
             var statement = connection.prepareStatement(
                     "SELECT (SELECT COUNT(*) FROM parking_bill), (SELECT COUNT(*) FROM audit_log)");
             var rows = statement.executeQuery()) {
            rows.next(); billsBefore = rows.getLong(1); auditBefore = rows.getLong(2);
        }
        var failure = assertThrows(java.sql.SQLException.class,
                () -> new JdbcCheckoutRepository(connections).checkOut(campus.id(), 2));
        assertEquals("45000", failure.getSQLState());
        try (var connection = connections.openConnection();
             var statement = connection.prepareStatement(
                     "SELECT (SELECT COUNT(*) FROM parking_bill), (SELECT COUNT(*) FROM audit_log)");
             var rows = statement.executeQuery()) {
            rows.next(); assertEquals(billsBefore, rows.getLong(1)); assertEquals(auditBefore, rows.getLong(2));
        }
    }
}
