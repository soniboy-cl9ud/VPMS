package com.vpms.dao;

import com.vpms.config.DatabaseConfig;
import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import com.vpms.service.DashboardService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in, read-only checks against the unchanged seeded MySQL database. */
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
        assertEquals(2, dashboard.locations(admin).size());
        assertEquals(java.util.List.of("CAMPUS"), dashboard.locations(campus).stream().map(ParkingLocation::code).toList());
        assertEquals(java.util.List.of("MARKET"), dashboard.locations(market).stream().map(ParkingLocation::code).toList());
        long campusId = dashboard.locations(campus).getFirst().id();
        long marketId = dashboard.locations(market).getFirst().id();
        assertEquals(4, dashboard.slots(campus, campusId).size());
        assertEquals(4, dashboard.slots(market, marketId).size());
        assertEquals(1, dashboard.slots(campus, campusId).stream()
                .filter(slot -> slot.availability() == ParkingSlot.Availability.OCCUPIED).count());
        assertEquals(1, dashboard.slots(market, marketId).stream()
                .filter(slot -> slot.availability() == ParkingSlot.Availability.DISABLED).count());
        assertThrows(SecurityException.class, () -> dashboard.slots(campus, marketId));
        var claimedAdmin = new AuthenticatedUser(campus.id(), campus.username(), campus.displayName(), UserRole.ADMIN);
        assertThrows(SecurityException.class, () -> dashboard.slots(claimedAdmin, marketId));
        assertTrue(new JdbcParkingReadRepository(connections).slotsFor(campus.id(), marketId).isEmpty());
        assertTrue(users.findByUsername("' OR '1'='1").isEmpty());
        var writes = new JdbcParkingWriteRepository(connections);
        assertTrue(writes.outstandingFines(campus.id(), "DL01AB1234").signum() > 0);
        assertEquals(0, writes.outstandingFines(campus.id(), "NEWPLATE9001").signum());
    }
}
