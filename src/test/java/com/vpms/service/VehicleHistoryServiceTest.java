package com.vpms.service;

import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class VehicleHistoryServiceTest {
    private final AuthenticatedUser admin=new AuthenticatedUser(1,"admin","Test admin",UserRole.ADMIN);
    @Test void normalizesPlateAndKeepsExactSearchSemantics() throws Exception {
        var searched=new AtomicReference<String>();
        var service=new VehicleHistoryService((actor,plate) -> { searched.set(plate); return new VehicleHistory(plate,Instant.now(),List.of(),List.of(),List.of(),List.of()); });
        assertTrue(service.search(admin," mh-12-ab-1234 ").visits().isEmpty()); assertEquals("MH12AB1234",searched.get());
        assertThrows(IllegalArgumentException.class,() -> service.search(admin,"' OR '1'='1"));
        assertThrows(IllegalArgumentException.class,() -> service.search(admin,"ABC"));
    }
    @Test void employeeAndMissingSessionNeverReachHistoryQueries() {
        var service=new VehicleHistoryService((actor,plate) -> { fail("Unauthorized query"); return null; });
        assertThrows(SecurityException.class,() -> service.search(new AuthenticatedUser(2,"staff","Staff",UserRole.EMPLOYEE),"MH12AB1234"));
        assertThrows(SecurityException.class,() -> service.search(null,"MH12AB1234"));
    }
}
