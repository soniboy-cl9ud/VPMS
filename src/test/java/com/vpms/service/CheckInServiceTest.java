package com.vpms.service;

import com.vpms.dao.*;
import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CheckInServiceTest {
    private final AuthenticatedUser user = new AuthenticatedUser(2, "staff", "Synthetic staff", UserRole.EMPLOYEE);

    @Test
    void selectedSlotDeterminesCategoryAndPlateIsNormalizedBeforePersistence() throws Exception {
        FakeParking fake = new FakeParking();
        var result = service(fake).assign(user, 10, 101, "mh-12-ab-1234");
        assertEquals("MH12AB1234", fake.plate);
        assertEquals(27, fake.categoryId); // Uses the database category ID, not a hardcoded enum ordinal.
        assertEquals(2, fake.actor);
        assertEquals(10, fake.location);
        assertEquals(101, fake.slot);
        assertEquals(90, result.sessionId());
        assertEquals(new BigDecimal("125.00"), result.outstandingFines());
        assertEquals("S-101", result.slotCode());
    }

    @Test
    void invalidPlateCannotReadFinesOrWriteSession() {
        var fake = new FakeParking();
        assertThrows(IllegalArgumentException.class, () -> service(fake).assign(user, 10, 101, "ABC"));
        assertEquals(0, fake.fineReads);
        assertEquals(0, fake.writes);
    }

    @Test
    void occupiedDisabledUnknownAndInactiveLocationsCannotBeAssigned() {
        var fake = new FakeParking();
        for (var availability : List.of(ParkingSlot.Availability.OCCUPIED, ParkingSlot.Availability.DISABLED)) {
            fake.availability = availability;
            assertThrows(CheckInException.class, () -> service(fake).assign(user, 10, 101, "MH12AB1234"));
        }
        fake.availability = ParkingSlot.Availability.AVAILABLE;
        assertThrows(CheckInException.class, () -> service(fake).assign(user, 10, 999, "MH12AB1234"));
        fake.locationActive = false;
        assertThrows(CheckInException.class, () -> service(fake).assign(user, 10, 101, "MH12AB1234"));
        assertEquals(0, fake.writes);
    }

    @Test
    void unassignedLocationsAndInactiveActorsCannotWrite() {
        var fake = new FakeParking();
        assertThrows(SecurityException.class, () -> service(fake).assign(user, 99, 101, "MH12AB1234"));
        fake.userActive = false;
        assertThrows(SecurityException.class, () -> service(fake).assign(user, 10, 101, "MH12AB1234"));
        assertEquals(0, fake.writes);
    }

    @Test
    void raceRejectionIsReportedWithoutLeakingJdbcDetails() {
        var fake = new FakeParking();
        fake.failure = new SQLException("Vehicle or slot already occupied at this time", "45000", 1644);
        var error = assertThrows(CheckInException.class, () -> service(fake).assign(user, 10, 101, "MH12AB1234"));
        assertTrue(error.getMessage().contains("already be parked"));
        assertEquals(1, fake.writes);
    }

    @Test
    void existingVehicleCategoryMismatchGetsActionableMessage() {
        var fake = new FakeParking();
        fake.failure = new SQLException("Vehicle category does not match", "45000", 1644);
        var error = assertThrows(CheckInException.class, () -> service(fake).assign(user, 10, 101, "MH12AB1234"));
        assertTrue(error.getMessage().contains("matching slot"));
    }

    @Test
    void networkFailureIsNotMisreportedAsARejectedTransaction() {
        var fake = new FakeParking();
        fake.failure = new SQLException("Synthetic network interruption", "08S01");
        assertSame(fake.failure, assertThrows(SQLException.class,
                () -> service(fake).assign(user, 10, 101, "MH12AB1234")));
    }

    private CheckInService service(FakeParking fake) { return new CheckInService(new DashboardService(fake), fake); }

    private static final class FakeParking implements ParkingReadRepository, ParkingWriteRepository {
        boolean userActive = true;
        boolean locationActive = true;
        ParkingSlot.Availability availability = ParkingSlot.Availability.AVAILABLE;
        int fineReads, writes, categoryId;
        long actor, location, slot;
        String plate;
        SQLException failure;
        public boolean isActiveUser(long user) { return userActive; }
        public List<ParkingLocation> locationsFor(long user) {
            return List.of(new ParkingLocation(10, "SYNTHETIC", "Test location", "Test address", locationActive));
        }
        public List<ParkingSlot> slotsFor(long user, long location) {
            return List.of(new ParkingSlot(101, "S-101", 27, VehicleCategory.LIGHT_FOUR_WHEELER, availability));
        }
        public BigDecimal outstandingFines(long user, String plate) {
            fineReads++;
            return new BigDecimal("125.00");
        }
        public Entry checkIn(long user, long location, String plate, int category, long slot) throws SQLException {
            writes++;
            actor = user; this.location = location; this.plate = plate; categoryId = category; this.slot = slot;
            if (failure != null) throw failure;
            return new Entry(90, Instant.parse("2026-10-19T10:00:00Z"));
        }
    }
}
