package com.vpms.service;

import com.vpms.dao.ParkingReadRepository;
import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class DashboardServiceTest {
    private final AuthenticatedUser employee = new AuthenticatedUser(2, "staff", "Test Employee", UserRole.EMPLOYEE);

    @Test
    void assignedLocationLoadsSlotsUsingSignedInActor() throws Exception {
        var repository = new FakeParking();
        var service = new DashboardService(repository);
        assertEquals(1, service.locations(employee).size());
        assertEquals(1, service.slots(employee, 10).size());
        assertEquals(2, repository.lastActor);
    }

    @Test
    void unassignedLocationCannotReachSlotQuery() {
        var repository = new FakeParking();
        assertThrows(SecurityException.class, () -> new DashboardService(repository).slots(employee, 99));
        assertEquals(0, repository.slotQueries);
    }

    @Test
    void inactiveAndMissingSessionsCannotReadData() {
        var repository = new FakeParking();
        repository.active = false;
        var service = new DashboardService(repository);
        assertThrows(SecurityException.class, () -> service.locations(employee));
        assertThrows(SecurityException.class, () -> service.slots(employee, 10));
        assertThrows(SecurityException.class, () -> service.locations(null));
        assertEquals(0, repository.slotQueries);
    }

    @Test
    void claimedAdminRoleCannotBypassRepositoryLocationAssignments() {
        var forgedRole = new AuthenticatedUser(2, "staff", "Test Employee", UserRole.ADMIN);
        assertThrows(SecurityException.class, () -> new DashboardService(new FakeParking()).slots(forgedRole, 99));
    }

    private static final class FakeParking implements ParkingReadRepository {
        boolean active = true;
        int slotQueries;
        long lastActor;
        public boolean isActiveUser(long actor) { lastActor = actor; return active; }
        public List<ParkingLocation> locationsFor(long actor) {
            lastActor = actor;
            return List.of(new ParkingLocation(10, "TEST", "Test location", "Synthetic address", true));
        }
        public List<ParkingSlot> slotsFor(long actor, long location) {
            slotQueries++;
            lastActor = actor;
            return List.of(new ParkingSlot(1, "A-01", 1, VehicleCategory.TWO_WHEELER, ParkingSlot.Availability.AVAILABLE));
        }
    }
}
