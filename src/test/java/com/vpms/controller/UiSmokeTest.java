package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.*;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in desktop smoke test. All credentials and dashboard records are synthetic. */
@EnabledIfSystemProperty(named = "vpms.ui.tests", matches = "true")
class UiSmokeTest {
    private Stage stage;
    private ApplicationController controller;

    @Test
    void loginSetupDashboardRolesAndLogoutWorkAcrossBackgroundRequests() throws Exception {
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        FakeBackend backend = new FakeBackend();
        try {
            fx(() -> {
                stage = new Stage();
                stage.setOpacity(0);
                controller = new ApplicationController(stage, backend);
                controller.showLogin();
                stage.show();
                click("open-password-setup");
                assertNotNull(node("setup-save"));
                assertEquals("", ((PasswordField) node("setup-owner-password")).getText());
                ((PasswordField) node("setup-owner-password")).setText("synthetic-owner");
                ((PasswordField) node("setup-new-password")).setText("Synthetic-new-password!");
                ((PasswordField) node("setup-confirm-password")).setText("Synthetic-new-password!");
                click("setup-save");
                return null;
            });
            until(() -> label("setup-status").startsWith("Password saved"));
            capture("setup");
            fx(() -> { click("setup-back"); signIn("admin", "wrong"); return null; });
            until(() -> label("login-status").startsWith("Invalid username"));
            fx(() -> {
                assertEquals("", ((PasswordField) node("login-password")).getText());
                signIn("admin", "Synthetic-ui-password!");
                return null;
            });
            until(() -> label("dashboard-counts").contains("Occupied: 1"));
            fx(() -> {
                assertEquals(2, ((ComboBox<?>) node("dashboard-locations")).getItems().size());
                @SuppressWarnings("unchecked") var locations = (ComboBox<ParkingLocation>) node("dashboard-locations");
                locations.getSelectionModel().select(1);
                return null;
            });
            until(() -> label("dashboard-counts").contains("Disabled: 1"));
            fx(() -> {
                assertTrue(((Button) node("checkin-assign")).isDisabled());
                slots().getSelectionModel().select(1); // Disabled slot must not accept a vehicle.
                assertTrue(((TextField) node("checkin-registration")).isDisabled());
                slots().getSelectionModel().select(0);
                assertFalse(((TextField) node("checkin-registration")).isDisabled());
                ((TextField) node("checkin-registration")).setText("ABC");
                click("checkin-assign");
                return null;
            });
            until(() -> label("checkin-status").startsWith("Use 4"));
            fx(() -> {
                backend.rejectNext = true;
                ((TextField) node("checkin-registration")).setText("mh-12-ab-1234");
                click("checkin-assign");
                return null;
            });
            until(() -> label("checkin-status").startsWith("Slot no longer available"));
            until(() -> label("dashboard-status").startsWith("Current database"));
            fx(() -> {
                slots().getSelectionModel().select(0);
                ((TextField) node("checkin-registration")).setText("mh-12-ab-1234");
                backend.holdWrite = true;
                click("checkin-assign");
                return null;
            });
            assertTrue(backend.writeStarted.await(10, TimeUnit.SECONDS));
            fx(() -> {
                assertTrue(((Button) node("dashboard-logout")).isDisabled());
                assertTrue(((ComboBox<?>) node("dashboard-locations")).isDisabled());
                assertTrue(((Button) node("checkin-assign")).isDisabled());
                return null;
            });
            backend.writeRelease.countDown();
            until(() -> label("checkin-status").startsWith("Assigned MH12AB1234 to B-01"));
            until(() -> label("dashboard-counts").contains("Occupied: 1"));
            fx(() -> {
                assertTrue(label("checkin-status").contains("Outstanding fines"));
                assertEquals("", ((TextField) node("checkin-registration")).getText());
                assertTrue(((Button) node("checkin-assign")).isDisabled());
                return null;
            });
            capture("dashboard");
            fx(() -> { slots().getSelectionModel().select(0); return null; });
            until(() -> label("checkout-preview").contains("MH12AB1234"));
            fx(() -> {
                assertEquals(0, backend.checkoutCalls);
                backend.rejectCheckoutOnce = true;
                click("checkout-confirm");
                return null;
            });
            until(() -> label("checkout-status").startsWith("Synthetic checkout rejection"));
            until(() -> label("dashboard-status").startsWith("Current database"));
            fx(() -> { slots().getSelectionModel().select(0); return null; });
            until(() -> label("checkout-preview").contains("Estimated parking charge: INR 20.00"));
            capture("checkout-preview");
            fx(() -> { backend.holdCheckout = true; click("checkout-confirm"); return null; });
            assertTrue(backend.checkoutStarted.await(10, TimeUnit.SECONDS));
            fx(() -> {
                assertTrue(((Button) node("dashboard-logout")).isDisabled());
                assertTrue(((TabPane) node("dashboard-tabs")).isDisabled());
                assertTrue(((Button) node("checkout-confirm")).isDisabled());
                return null;
            });
            backend.checkoutRelease.countDown();
            until(() -> node("bill-details") instanceof TextArea text && text.getText().contains("PAYMENT DUE"));
            until(() -> label("dashboard-counts").contains("Available: 1"));
            fx(() -> {
                String receipt = ((TextArea) node("bill-details")).getText();
                assertTrue(receipt.contains("Bill") || receipt.contains("BILL #501"));
                assertTrue(receipt.contains("Outstanding: INR 20.00"));
                assertTrue(receipt.contains("Paid: INR 0.00"));
                assertEquals(2, backend.checkoutCalls);
                return null;
            });
            capture("bill");
            fx(() -> { ((TabPane) node("dashboard-tabs")).getSelectionModel().select(0); return null; });
            fx(() -> {
                assertEquals(ParkingSlot.Availability.AVAILABLE, slots().getItems().getFirst().availability());
                return null;
            });
            capture("freed-slot");
            fx(() -> { click("dashboard-logout"); signIn("admin", "Synthetic-ui-password!"); return null; });
            until(() -> label("dashboard-counts").contains("Occupied: 1"));
            fx(() -> {
                ((ComboBox<?>) node("dashboard-locations")).getSelectionModel().select(1);
                return null;
            });
            until(() -> label("dashboard-counts").contains("Disabled: 1"));
            fx(() -> { ((TabPane) node("dashboard-tabs")).getSelectionModel().select(1); return null; });
            until(() -> node("bill-details") instanceof TextArea text && text.getText().contains("BILL #501"));
            fx(() -> {
                backend.overstayMode = true;
                backend.assigned.add(2L);
                ((TabPane) node("dashboard-tabs")).getSelectionModel().select(0);
                click("dashboard-refresh");
                return null;
            });
            until(() -> label("dashboard-counts").contains("Overdue: 1"));
            fx(() -> { slots().getSelectionModel().select(0); return null; });
            until(() -> label("checkout-preview").contains("Estimated overstay fine: INR 100.00"));
            fx(() -> {
                assertTrue(label("checkout-preview").contains("OVERDUE"));
                assertTrue(label("checkout-preview").contains("Estimated parking + overstay: INR 380.00"));
                assertEquals(ParkingSlot.Availability.OCCUPIED, slots().getItems().getFirst().availability());
                return null;
            });
            capture("overstay-preview");
            fx(() -> { click("checkout-confirm"); return null; });
            until(() -> node("bill-details") instanceof TextArea text
                    && text.getText().contains("Overstay fine #601: INR 100.00"));
            fx(() -> {
                assertTrue(((TextArea) node("bill-details")).getText().contains("Combined outstanding: INR 380.00"));
                return null;
            });
            capture("overstay-bill");
            fx(() -> { click("dashboard-logout"); return null; });
            fx(() -> {
                assertEquals("", ((TextField) node("login-username")).getText());
                signIn("campus.staff", "Synthetic-ui-password!");
                return null;
            });
            until(() -> label("dashboard-counts").contains("Occupied: 1"));
            fx(() -> {
                assertEquals(1, ((ComboBox<?>) node("dashboard-locations")).getItems().size());
                backend.block = true;
                click("dashboard-refresh");
                return null;
            });
            assertTrue(backend.started.await(10, TimeUnit.SECONDS));
            fx(() -> { click("dashboard-logout"); return null; });
            backend.release.countDown();
            backend.writeRelease.countDown();
            assertTrue(backend.finished.await(10, TimeUnit.SECONDS));
            Thread.sleep(150);
            fx(() -> {
                assertNotNull(node("login-submit"));
                assertNull(node("dashboard-slots"));
                return null;
            });
            capture("login");
        } finally {
            backend.release.countDown();
            backend.checkoutRelease.countDown();
            fx(() -> { if (controller != null) controller.close(); if (stage != null) stage.close(); return null; });
            Platform.exit();
        }
    }

    private Node node(String id) { return stage.getScene().lookup("#" + id); }
    @SuppressWarnings("unchecked")
    private TableView<ParkingSlot> slots() { return (TableView<ParkingSlot>) node("dashboard-slots"); }
    private String label(String id) {
        Node found = node(id);
        return found instanceof Label value ? value.getText() : "";
    }
    private void click(String id) { ((Button) node(id)).fire(); }
    private void signIn(String username, String password) {
        ((TextField) node("login-username")).setText(username);
        ((PasswordField) node("login-password")).setText(password);
        click("login-submit");
    }
    private void until(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (System.nanoTime() < deadline) {
            if (fx(condition::getAsBoolean)) return;
            Thread.sleep(25);
        }
        fail("Timed out waiting for UI transition");
    }
    private static <T> T fx(Callable<T> action) throws Exception {
        FutureTask<T> future = new FutureTask<>(action);
        Platform.runLater(future);
        return future.get(15, TimeUnit.SECONDS);
    }
    private void capture(String name) throws Exception {
        fx(() -> {
            if (stage.getScene().getRoot() instanceof ScrollPane scroll) scroll.setVvalue(0);
            return null;
        });
        Thread.sleep(150); // Allow the ScrollPane's viewport to render after scrolling.
        fx(() -> {
        stage.getScene().getRoot().applyCss();
        stage.getScene().getRoot().layout();
        var image = stage.getScene().snapshot(null);
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        var output = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
            output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        var directory = java.nio.file.Path.of("target", "ui-smoke");
        java.nio.file.Files.createDirectories(directory);
        javax.imageio.ImageIO.write(output, "png", directory.resolve(name + ".png").toFile());
        return null;
        });
    }

    private static final class FakeBackend implements VpmsBackend {
        volatile boolean block;
        volatile boolean rejectNext;
        volatile boolean holdWrite;
        volatile boolean rejectCheckoutOnce;
        volatile boolean holdCheckout;
        volatile int checkoutCalls;
        volatile boolean overstayMode;
        final CountDownLatch checkoutStarted = new CountDownLatch(1);
        final CountDownLatch checkoutRelease = new CountDownLatch(1);
        final java.util.Map<Long, ParkingBill> savedBills = new ConcurrentHashMap<>();
        final java.util.Set<Long> assigned = java.util.concurrent.ConcurrentHashMap.newKeySet();
        final CountDownLatch writeStarted = new CountDownLatch(1);
        final CountDownLatch writeRelease = new CountDownLatch(1);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch finished = new CountDownLatch(1);
        public AuthenticatedUser login(String name, char[] password) throws Exception {
            try {
                if (!java.util.Arrays.equals(password, "Synthetic-ui-password!".toCharArray()))
                    throw new AuthenticationException();
                return new AuthenticatedUser(name.equals("admin") ? 1 : 2, name, "Synthetic " + name,
                        name.equals("admin") ? UserRole.ADMIN : UserRole.EMPLOYEE);
            } finally { java.util.Arrays.fill(password, '\0'); }
        }
        public List<ParkingLocation> locations(AuthenticatedUser user) {
            var campus = new ParkingLocation(1, "CAMPUS", "College Main Gate", "Synthetic campus address", true);
            var market = new ParkingLocation(2, "MARKET", "City Market Parking", "Synthetic market address", true);
            return user.role() == UserRole.ADMIN ? List.of(campus, market) : List.of(campus);
        }
        public List<ParkingSlot> slots(AuthenticatedUser user, long location) throws Exception {
            if (block) {
                started.countDown();
                release.await(10, TimeUnit.SECONDS);
                finished.countDown();
            }
            return List.of(new ParkingSlot(1, "B-01", 1, VehicleCategory.TWO_WHEELER, assigned.contains(location)
                    ? ParkingSlot.Availability.OCCUPIED : ParkingSlot.Availability.AVAILABLE,
                    overstayMode && location == 2 && assigned.contains(location)),
                    new ParkingSlot(2, "C-01", 2, VehicleCategory.LIGHT_FOUR_WHEELER, location == 1
                            ? ParkingSlot.Availability.OCCUPIED : ParkingSlot.Availability.DISABLED));
        }
        public boolean checkDatabase() { return true; }
        public CheckInResult checkIn(AuthenticatedUser user, long location, long slot, String plate) throws Exception {
            String normalized = new TwoWheeler(plate).getRegistrationNumber();
            if (rejectNext) { rejectNext = false; throw new CheckInException("Slot no longer available."); }
            if (holdWrite) { writeStarted.countDown(); writeRelease.await(10, TimeUnit.SECONDS); }
            assigned.add(location);
            return new CheckInResult(99, location, slot, normalized, "B-01", java.time.Instant.now(),
                    new java.math.BigDecimal("125.00"));
        }
        public CheckoutPreview checkoutPreview(AuthenticatedUser user, long location, long slot) throws Exception {
            if (!assigned.contains(location)) throw new CheckoutException("No active visit.");
            var entry = java.time.Instant.parse("2026-10-19T06:00:00Z");
            var visit = new ParkingVisit(99, location, slot, "B-01", "MH12AB1234", entry, new java.math.BigDecimal("20.00"),
                    overstayMode ? new OverstayTerms(12, 60, new java.math.BigDecimal("50.00")) : null);
            if (overstayMode) return new CheckoutPreview(visit, entry.plusSeconds(13*3600+60), 14,
                    new java.math.BigDecimal("280.00"), 2, new java.math.BigDecimal("100.00"));
            return new CheckoutPreview(visit, entry.plusSeconds(1800), 1, new java.math.BigDecimal("20.00"));
        }
        public CheckoutResult checkOut(AuthenticatedUser user, long location, long slot, long expectedSession) throws Exception {
            checkoutCalls++;
            if (rejectCheckoutOnce) { rejectCheckoutOnce = false; throw new CheckoutException("Synthetic checkout rejection."); }
            if (holdCheckout) { checkoutStarted.countDown(); checkoutRelease.await(10, TimeUnit.SECONDS); }
            assertEquals(99, expectedSession);
            assigned.remove(location);
            var entry = java.time.Instant.parse("2026-10-19T06:00:00Z");
            var amount = new java.math.BigDecimal(overstayMode ? "280.00" : "20.00");
            var bill = new ParkingBill(overstayMode ? 502 : 501, expectedSession, location, slot, "Synthetic Market", "B-01", "MH12AB1234",
                    entry, entry.plusSeconds(overstayMode ? 13*3600+60 : 2400), overstayMode ? 14 : 1,
                    new java.math.BigDecimal("20.00"), amount, java.math.BigDecimal.ZERO, amount,
                    overstayMode ? new OverstayFine(601, 2, new java.math.BigDecimal("100.00"),
                            java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, new java.math.BigDecimal("100.00")) : null);
            savedBills.put(location, bill);
            return new CheckoutResult(bill.billId(), expectedSession, java.util.Optional.of(bill), false);
        }
        public List<ParkingBill> bills(AuthenticatedUser user, long location) {
            return savedBills.containsKey(location) ? List.of(savedBills.get(location)) : List.of();
        }
        public void setPassword(String owner, char[] secret, String account, char[] first, char[] second) {
            assertEquals("admin", account);
            assertArrayEquals(first, second);
        }
    }
}
