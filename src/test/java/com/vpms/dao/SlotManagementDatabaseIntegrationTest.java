package com.vpms.dao;

import com.vpms.config.DatabaseConfig;
import com.vpms.db.ConnectionFactory;
import com.vpms.model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="vpms.slot.tests",matches="true")
class SlotManagementDatabaseIntegrationTest {
    private ConnectionFactory factory;
    private JdbcSlotManagementRepository repository;
    @BeforeEach void isolatedOnly() throws Exception {
        factory=new ConnectionFactory(DatabaseConfig.load());repository=new JdbcSlotManagementRepository(factory);
        assertEquals(1,number("SELECT IF(@@port=0 AND @@skip_networking=1,1,0)"));
        assertEquals(1,number("SELECT COUNT(*) FROM overstay_test_guard WHERE marker='ISOLATED_OVERSTAY_TEST_ONLY'"));
    }
    private long number(String sql) throws Exception {
        try(var connection=factory.openConnection();var statement=connection.createStatement();var rows=statement.executeQuery(sql)) {rows.next();return rows.getLong(1);}
    }
    private String code() {return "T"+UUID.randomUUID().toString().replace("-","").substring(0,15).toUpperCase(Locale.ROOT);}
    private ManagedSlot slot(long id) throws Exception {return repository.slots(1,1).stream().filter(value -> value.id()==id).findFirst().orElseThrow();}
    @Test void addIsCanonicalUniquePerSiteAndAuditedOnlyOnce() throws Exception {
        String code=code();long id=repository.add(1,1," "+code.toLowerCase(Locale.ROOT)+" ",VehicleCategory.TWO_WHEELER);
        assertEquals(id,repository.add(1,1,code,VehicleCategory.TWO_WHEELER));assertTrue(slot(id).enabled());assertEquals(code,slot(id).code());
        assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='ADD_SLOT' AND entity_id="+id));
        assertNotEquals(id,repository.add(1,2,code,VehicleCategory.TWO_WHEELER));
        assertThrows(SQLException.class,() -> repository.add(1,1,code,VehicleCategory.HEAVY_FOUR_WHEELER));
    }
    @Test void runtimeRejectsStaffForgedInactiveUnknownLocationAndInvalidInput() throws Exception {
        assertFalse(repository.isAdmin(2));assertFalse(repository.isAdmin(999));assertTrue(repository.slots(2,1).isEmpty());
        assertEquals("45000",assertThrows(SQLException.class,() -> repository.add(2,1,code(),VehicleCategory.TWO_WHEELER)).getSQLState());
        assertThrows(SQLException.class,() -> repository.add(999,1,code(),VehicleCategory.TWO_WHEELER));
        assertThrows(SQLException.class,() -> repository.add(1,99999,code(),VehicleCategory.TWO_WHEELER));
        for(String code:List.of("bad code","-BAD","A".repeat(21))) assertThrows(SQLException.class,() -> repository.add(1,1,code,VehicleCategory.TWO_WHEELER));
        try(var connection=factory.openConnection();var statement=connection.createStatement()) {
            assertThrows(SQLException.class,() -> statement.executeUpdate("UPDATE parking_slot SET is_enabled=0 WHERE slot_id=1"));
        }
    }
    @Test void disabledSlotRejectsEntryAndEnablingRestoresItWithoutErasingHistory() throws Exception {
        long id=repository.add(1,1,code(),VehicleCategory.TWO_WHEELER);repository.setEnabled(1,1,id,false);
        repository.setEnabled(1,1,id,false);assertEquals("DISABLED",slot(id).availability());
        assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='SET_SLOT_ENABLED' AND entity_id="+id));
        var writer=new JdbcParkingWriteRepository(factory);
        assertThrows(SQLException.class,() -> writer.checkIn(2,1,"T"+id+"BIKE",1,id));
        repository.setEnabled(1,1,id,true);assertEquals("AVAILABLE",slot(id).availability());
        assertThrows(SQLException.class,() -> repository.setEnabled(2,1,id,false));
        assertThrows(SQLException.class,() -> repository.setEnabled(1,2,id,false));
    }
    @Test void disablingOccupiedSlotPreservesVisitAndCheckoutLeavesItDisabled() throws Exception {
        long id=repository.add(1,1,code(),VehicleCategory.TWO_WHEELER);
        long session=new JdbcParkingWriteRepository(factory).checkIn(2,1,"T"+id+"BIKE",1,id).sessionId();
        repository.setEnabled(1,1,id,false);assertFalse(slot(id).enabled());assertEquals("OCCUPIED",slot(id).availability());
        assertNotNull(slot(id).plate());assertEquals(1,number("SELECT COUNT(*) FROM parking_session WHERE session_id="+session+" AND exit_at IS NULL"));
        new JdbcCheckoutRepository(factory).checkOut(2,session);
        assertEquals("DISABLED",slot(id).availability());assertEquals(1,number("SELECT COUNT(*) FROM parking_session WHERE slot_id="+id));
    }
    @Test void concurrentDuplicateAddsReturnSameSlotAndOnlyOneAudit() throws Exception {
        String code=code();var start=new CountDownLatch(1);
        try(var workers=Executors.newFixedThreadPool(2)) {
            Callable<Long> add=() -> {start.await();return repository.add(1,1,code,VehicleCategory.TWO_WHEELER);};
            var a=workers.submit(add);var b=workers.submit(add);start.countDown();long id=a.get(15,TimeUnit.SECONDS);
            assertEquals(id,b.get(15,TimeUnit.SECONDS));assertEquals(1,number("SELECT COUNT(*) FROM audit_log WHERE action='ADD_SLOT' AND entity_id="+id));
        }
        assertEquals(1,number("SELECT COUNT(*) FROM schema_version WHERE version='1.2.0'"));
    }
}
