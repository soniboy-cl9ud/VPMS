package com.vpms.service;

import com.vpms.config.DatabaseConfig;
import com.vpms.dao.JdbcParkingReadRepository;
import com.vpms.dao.JdbcUserRepository;
import com.vpms.dao.JdbcParkingWriteRepository;
import com.vpms.model.CheckInResult;
import com.vpms.model.CheckoutPreview;
import com.vpms.model.CheckoutResult;
import com.vpms.model.ParkingBill;
import com.vpms.dao.JdbcCheckoutRepository;
import com.vpms.db.ConnectionFactory;
import com.vpms.db.DatabaseHealthCheck;
import com.vpms.model.AuthenticatedUser;
import com.vpms.model.ParkingLocation;
import com.vpms.model.ParkingSlot;
import com.vpms.model.PaymentWorkspace;
import com.vpms.model.PaymentDraft;
import com.vpms.model.PaymentResult;
import com.vpms.model.VehicleHistory;
import com.vpms.dao.JdbcPaymentRepository;
import com.vpms.dao.JdbcVehicleHistoryRepository;
import com.vpms.dao.JdbcFineRepository;
import com.vpms.model.FineWorkspace;
import com.vpms.model.FineActionResult;
import java.math.BigDecimal;
import java.util.List;

public final class JdbcVpmsBackend implements VpmsBackend {
    // Initialized lazily by a background request, so bcrypt never delays the UI thread.
    private static final class Hashes {
        private static final PasswordHasher INSTANCE = new PasswordHasher();
    }

    @Override
    public AuthenticatedUser login(String username, char[] password) throws Exception {
        try {
            if (!DatabaseHealthCheck.check()) throw new SchemaUpdateRequiredException();
            return new AuthenticationService(new JdbcUserRepository(
                    new ConnectionFactory(DatabaseConfig.load())), Hashes.INSTANCE).login(username, password);
        } finally {
            if (password != null) java.util.Arrays.fill(password, '\0');
        }
    }

    private DashboardService dashboard() throws Exception {
        return new DashboardService(new JdbcParkingReadRepository(new ConnectionFactory(DatabaseConfig.load())));
    }

    @Override
    public List<ParkingLocation> locations(AuthenticatedUser user) throws Exception {
        return dashboard().locations(user);
    }

    @Override
    public List<ParkingSlot> slots(AuthenticatedUser user, long locationId) throws Exception {
        return dashboard().slots(user, locationId);
    }

    @Override
    public boolean checkDatabase() throws Exception { return DatabaseHealthCheck.check(); }

    @Override
    public CheckInResult checkIn(AuthenticatedUser user, long locationId, long slotId, String plate) throws Exception {
        var connections = new ConnectionFactory(DatabaseConfig.load());
        return new CheckInService(new DashboardService(new JdbcParkingReadRepository(connections)),
                new JdbcParkingWriteRepository(connections)).assign(user, locationId, slotId, plate);
    }

    private CheckoutService checkoutService() throws Exception {
        var connections = new ConnectionFactory(DatabaseConfig.load());
        return new CheckoutService(new DashboardService(new JdbcParkingReadRepository(connections)),
                new JdbcCheckoutRepository(connections));
    }

    @Override
    public CheckoutPreview checkoutPreview(AuthenticatedUser user, long locationId, long slotId) throws Exception {
        return checkoutService().preview(user, locationId, slotId);
    }

    @Override
    public CheckoutResult checkOut(AuthenticatedUser user, long locationId, long slotId, long expectedSessionId) throws Exception {
        return checkoutService().checkout(user, locationId, slotId, expectedSessionId);
    }

    @Override
    public List<ParkingBill> bills(AuthenticatedUser user, long locationId) throws Exception {
        return checkoutService().bills(user, locationId);
    }

    private PaymentService paymentService() throws Exception {
        var connections=new ConnectionFactory(DatabaseConfig.load());
        return new PaymentService(new DashboardService(new JdbcParkingReadRepository(connections)),
                new JdbcPaymentRepository(connections), FilePaymentJournal.local());
    }
    @Override public PaymentWorkspace payments(AuthenticatedUser user, long locationId) throws Exception {
        return paymentService().workspace(user, locationId);
    }
    @Override public PaymentResult recordPayment(AuthenticatedUser user, long locationId, PaymentDraft draft) throws Exception {
        return paymentService().record(user, locationId, draft);
    }
    @Override public VehicleHistory vehicleHistory(AuthenticatedUser user, String plate) throws Exception {
        return new VehicleHistoryService(new JdbcVehicleHistoryRepository(new ConnectionFactory(DatabaseConfig.load()))).search(user, plate);
    }

    private FineService fineService() throws Exception {
        var connections=new ConnectionFactory(DatabaseConfig.load());
        return new FineService(new DashboardService(new JdbcParkingReadRepository(connections)),new JdbcFineRepository(connections));
    }
    @Override public FineWorkspace fines(AuthenticatedUser user,long location) throws Exception { return fineService().workspace(user,location); }
    @Override public FineActionResult issueFine(AuthenticatedUser user,long location,long session,BigDecimal amount,String reason) throws Exception {
        return fineService().issue(user,location,session,amount,reason);
    }
    @Override public FineActionResult requestWaiver(AuthenticatedUser user,long location,long fine,BigDecimal amount,String reason) throws Exception {
        return fineService().request(user,location,fine,amount,reason);
    }
    @Override public FineActionResult decideWaiver(AuthenticatedUser user,long location,long waiver,boolean approve,BigDecimal amount,String reason) throws Exception {
        return fineService().decide(user,location,waiver,approve,amount,reason);
    }

    private SlotManagementService slotManagement() throws Exception {
        var connections=new ConnectionFactory(DatabaseConfig.load());
        return new SlotManagementService(new DashboardService(new JdbcParkingReadRepository(connections)),
                new com.vpms.dao.JdbcSlotManagementRepository(connections));
    }
    @Override public List<com.vpms.model.ManagedSlot> managedSlots(AuthenticatedUser user,long location) throws Exception {
        return slotManagement().list(user,location);
    }
    @Override public long addSlot(AuthenticatedUser user,long location,String code,com.vpms.model.VehicleCategory category) throws Exception {
        return slotManagement().add(user,location,code,category);
    }
    @Override public void setSlotEnabled(AuthenticatedUser user,long location,long slot,boolean enabled) throws Exception {
        slotManagement().setEnabled(user,location,slot,enabled);
    }

    @Override public com.vpms.model.ParkingReport report(AuthenticatedUser user,com.vpms.model.ReportFilter filter) throws Exception {
        return new ReportService(new com.vpms.dao.JdbcReportRepository(new ConnectionFactory(DatabaseConfig.load()))).load(user,filter);
    }

    @Override
    public void setPassword(String owner, char[] ownerPassword, String username,
                            char[] newPassword, char[] confirmation) throws Exception {
        try {
            new PasswordProvisioner(DatabaseConfig.load(), Hashes.INSTANCE)
                    .setPassword(owner, ownerPassword, username, newPassword, confirmation);
        } finally {
            if (ownerPassword != null) java.util.Arrays.fill(ownerPassword, '\0');
            if (newPassword != null) java.util.Arrays.fill(newPassword, '\0');
            if (confirmation != null) java.util.Arrays.fill(confirmation, '\0');
        }
    }
}
