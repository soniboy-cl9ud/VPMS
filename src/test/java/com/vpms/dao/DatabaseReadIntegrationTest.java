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
    }
}
