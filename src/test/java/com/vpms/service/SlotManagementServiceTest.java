package com.vpms.service;

import com.vpms.dao.*;
import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import java.sql.SQLException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SlotManagementServiceTest {
    private final AuthenticatedUser admin=new AuthenticatedUser(1,"admin","Admin",UserRole.ADMIN);
    private static final class Fake implements SlotManagementRepository,ParkingReadRepository {
        boolean admin=true;int writes;String code;SQLException failure;
        public boolean isAdmin(long actor) {return admin;}
        public boolean isActiveUser(long actor) {return true;}
        public List<ParkingLocation> locationsFor(long actor) {return List.of(new ParkingLocation(1,"TEST","Test","Test",true));}
        public List<ParkingSlot> slotsFor(long actor,long site) {return List.of();}
        public List<ManagedSlot> slots(long actor,long site) {return List.of();}
        public long add(long actor,long site,String code,VehicleCategory category) throws SQLException {writes++;if(failure!=null)throw failure;this.code=code;return 77;}
        public void setEnabled(long actor,long site,long slot,boolean enabled) throws SQLException {writes++;if(failure!=null)throw failure;}
        SlotManagementService service(){return new SlotManagementService(new DashboardService(this),this);}
    }
    @Test void canonicalCodesAndCategoryArePassedToRepository() throws Exception {
        var fake=new Fake();assertEquals(77,fake.service().add(admin,1," c-05 ",VehicleCategory.LIGHT_FOUR_WHEELER));assertEquals("C-05",fake.code);
    }
    @Test void invalidCodesAndMissingCategoryNeverWrite() {
        var fake=new Fake();for(String code:List.of(""," ","-A","a b","A/1","A".repeat(21)))
            assertThrows(IllegalArgumentException.class,() -> fake.service().add(admin,1,code,VehicleCategory.TWO_WHEELER));
        assertThrows(IllegalArgumentException.class,() -> fake.service().add(admin,1,"B-01",null));assertEquals(0,fake.writes);
    }
    @Test void forgedOrChangedRoleAndUnknownSiteCannotManage() {
        var fake=new Fake();var employee=new AuthenticatedUser(2,"staff","Staff",UserRole.EMPLOYEE);
        assertThrows(SecurityException.class,() -> fake.service().list(employee,1));
        fake.admin=false;assertThrows(SecurityException.class,() -> fake.service().setEnabled(admin,1,1,false));
        fake.admin=true;assertThrows(SecurityException.class,() -> fake.service().add(admin,99,"B-05",VehicleCategory.TWO_WHEELER));assertEquals(0,fake.writes);
    }
    @Test void sqlBusinessErrorsAreSafeAndNetworkErrorsAreNotReplayed() {
        var fake=new Fake();fake.failure=new SQLException("Private database text","45000");
        assertFalse(assertThrows(IllegalArgumentException.class,() -> fake.service().add(admin,1,"C-05",VehicleCategory.LIGHT_FOUR_WHEELER)).getMessage().contains("Private"));
        fake.failure=new SQLException("Lost response","08S01");assertSame(fake.failure,assertThrows(SQLException.class,() -> fake.service().setEnabled(admin,1,1,false)));assertEquals(2,fake.writes);
    }
}
