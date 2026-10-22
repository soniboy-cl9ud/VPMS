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
                ((TitledPane)node("login-tools")).setExpanded(true);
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
            capture("checkout-reachability");
            fx(() -> {assertReachable("checkout-confirm");return null;});
            exerciseCheckoutViewport("checkout-compact",940,680,true);
            exerciseCheckoutViewport("checkout-standard",1136,839,false);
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
            exerciseCheckoutViewport("overstay-compact",940,680,true);
            exerciseCheckoutViewport("overstay-standard",1136,839,false);
            capture("overstay-preview");
            fx(() -> {assertReachable("checkout-confirm");click("checkout-confirm");return null;});
            until(() -> node("bill-details") instanceof TextArea text
                    && text.getText().contains("Overstay fine #601: INR 100.00"));
            fx(() -> {
                assertTrue(((TextArea) node("bill-details")).getText().contains("Combined outstanding: INR 380.00"));
                return null;
            });
            capture("overstay-bill");
            fx(() -> { click("bill-collect-payment"); return null; });
            until(() -> node("payment-target") instanceof ComboBox<?> box && box.getValue()!=null);
            fx(() -> {
                ((TextField)node("payment-amount")).setText("1.001"); click("payment-submit"); return null;
            });
            until(() -> label("payment-status").contains("two decimal"));
            fx(() -> {
                ((TextField)node("payment-amount")).setText("100");
                @SuppressWarnings("unchecked") var methods=(ComboBox<PaymentMethod>)node("payment-method"); methods.setValue(PaymentMethod.UPI);
                click("payment-submit");return null;
            });
            until(() -> label("payment-status").contains("payment reference"));
            capture("payment-form");
            fx(() -> {
                @SuppressWarnings("unchecked") var methods=(ComboBox<PaymentMethod>)node("payment-method"); methods.setValue(PaymentMethod.CASH);
                backend.holdPayment=true;backend.losePaymentResponseOnce=true;
                click("payment-submit");click("payment-submit");return null;
            });
            assertTrue(backend.paymentStarted.await(10,TimeUnit.SECONDS));
            fx(() -> {
                assertTrue(((Button)node("payment-submit")).isDisabled());
                assertTrue(((Button)node("dashboard-logout")).isDisabled());return null;
            });
            backend.paymentRelease.countDown();
            until(() -> label("payment-status").contains("Unconfirmed payment saved"));
            var originalKey=backend.pending.draft().requestKey();
            fx(() -> {
                assertTrue(((TextField)node("payment-amount")).isDisabled());
                assertEquals(1,backend.paymentCalls);click("payment-submit");return null;
            });
            until(() -> label("payment-status").contains("Existing payment recovered"));
            fx(() -> {
                assertEquals(originalKey,backend.savedPayments.values().iterator().next().requestKey());
                assertEquals(1,backend.savedPayments.size());assertEquals(2,backend.paymentCalls);
                @SuppressWarnings("unchecked") var choices=(ComboBox<PaymentTarget>)node("payment-target");
                choices.getSelectionModel().selectFirst();
                @SuppressWarnings("unchecked") var methods=(ComboBox<PaymentMethod>)node("payment-method"); methods.setValue(PaymentMethod.CARD);
                ((TextField)node("payment-reference")).setText("TEST-CARD-RECEIPT");click("payment-submit");return null;
            });
            until(() -> label("payment-status").contains("Receipt #702"));
            fx(() -> {
                ((TabPane)node("dashboard-tabs")).getSelectionModel().select(1);return null;
            });
            until(() -> node("bill-details") instanceof TextArea text && text.getText().contains("Combined outstanding: INR 100.00"));
            fx(() -> { click("bill-collect-payment");return null; });
            until(() -> node("payment-target") instanceof ComboBox<?> choices && choices.getValue() instanceof PaymentTarget target && target.kind()==PaymentKind.FINE);
            fx(() -> {
                assertEquals("100.00",((TextField)node("payment-amount")).getText());
                @SuppressWarnings("unchecked") var methods=(ComboBox<PaymentMethod>)node("payment-method"); methods.setValue(PaymentMethod.UPI);
                ((TextField)node("payment-reference")).setText("TEST-UPI-RECEIPT");click("payment-submit");return null;
            });
            until(() -> label("payment-status").contains("Receipt #703"));
            until(() -> node("payment-target") instanceof ComboBox<?> choices && choices.getItems().isEmpty());
            capture("payment-receipt");
            fx(() -> {
                assertTrue(((Button)node("payment-submit")).isDisabled());
                assertEquals(3,backend.savedPayments.size());
                ((TabPane)node("dashboard-tabs")).getSelectionModel().select(1);return null;
            });
            until(() -> node("bill-details") instanceof TextArea text && text.getText().contains("Status (parking + overstay): PAID"));
            fx(() -> {
                ((TabPane)node("dashboard-tabs")).getSelectionModel().select(3);
                ((TextField)node("history-plate")).setText("ABC");click("history-search");return null;
            });
            until(() -> label("history-status").startsWith("Use 4"));
            fx(() -> {
                ((TextField)node("history-plate")).setText("mh-12-ab-1234");click("history-search");return null;
            });
            until(() -> label("history-status").contains("2 visits across 2 locations"));
            capture("vehicle-history");
            fx(() -> {
                assertEquals("MH12AB1234",((TextField)node("history-plate")).getText());
                assertTrue(((TextArea)node("history-details")).getText().contains("Synthetic Market"));
                backend.holdHistory=true;click("history-search");return null;
            });
            assertTrue(backend.historyStarted.await(10,TimeUnit.SECONDS));
            fx(() -> { click("history-clear");return null; });
            backend.historyRelease.countDown();
            assertTrue(backend.historyFinished.await(10,TimeUnit.SECONDS));Thread.sleep(100);
            fx(() -> {
                assertEquals("",((TextArea)node("history-details")).getText());
                assertTrue(((TableView<?>)node("history-visits")).getItems().isEmpty());
                click("dashboard-logout");signIn("admin","Synthetic-ui-password!");return null;
            });
            until(() -> label("dashboard-counts").contains("Occupied: 1"));
            fx(() -> { ((ComboBox<?>)node("dashboard-locations")).getSelectionModel().select(1);return null; });
            until(() -> label("dashboard-counts").contains("Disabled: 1"));
            fx(() -> { ((TabPane)node("dashboard-tabs")).getSelectionModel().select(2);return null; });
            until(() -> node("payment-receipts") instanceof TableView<?> table && table.getItems().size()==3);
            exerciseFines(backend);
            fx(() -> {openDashboardTab("Slot management");return null;});
            until(() -> label("slot-admin-status").startsWith("Slot settings loaded"));
            fx(() -> {text("slot-admin-code"," c-05 ");click("slot-admin-add");return null;});
            until(() -> label("slot-admin-status").startsWith("Saved."));
            fx(() -> {
                @SuppressWarnings("unchecked") var managed=(TableView<ManagedSlot>)node("managed-slots");
                assertEquals("C-05",managed.getItems().getFirst().code());
                managed.getSelectionModel().selectFirst();click("slot-admin-disable");return null;
            });
            until(() -> label("slot-admin-status").startsWith("Saved.") && ((TableView<?>)node("managed-slots")).getItems().size()==1);
            fx(() -> {
                @SuppressWarnings("unchecked") var managed=(TableView<ManagedSlot>)node("managed-slots");
                assertFalse(managed.getItems().getFirst().enabled());managed.getSelectionModel().selectFirst();
                assertTrue(((Button)node("slot-admin-disable")).isDisabled());click("slot-admin-enable");return null;
            });
            until(() -> label("slot-admin-status").startsWith("Saved.") && ((TableView<?>)node("managed-slots")).getItems().size()==1);
            fx(() -> {
                assertTrue(((ManagedSlot)((TableView<?>)node("managed-slots")).getItems().getFirst()).enabled());
                text("slot-admin-code","invalid code");click("slot-admin-add");return null;
            });
            until(() -> label("slot-admin-status").startsWith("Use 1"));
            capture("slot-management",1);
            fx(() -> {openDashboardTab("Reports");return null;});
            until(() -> label("report-status").startsWith("Report ready"));
            fx(() -> {
                ((DatePicker)node("report-from")).setValue(java.time.LocalDate.of(2026,10,17));
                ((DatePicker)node("report-to")).setValue(java.time.LocalDate.of(2026,10,18));
                ((CheckBox)node("report-all-locations")).setSelected(true);
                assertTrue(((Button)node("report-export")).isDisabled());click("report-generate");return null;
            });
            until(() -> label("report-status").startsWith("Report ready"));
            fx(() -> {
                assertEquals(4,((TableView<?>)node("report-days")).getItems().size());
                assertEquals(2,((TableView<?>)node("report-current")).getItems().size());
                assertFalse(((Button)node("report-export")).isDisabled());
                assertTrue(label("report-summary").contains("Collected: INR 160.00"));return null;
            });
            capture("reports");capture("report-current-balances",1);
            fx(() -> {((DatePicker)node("report-to")).setValue(java.time.LocalDate.of(2026,10,16));click("report-generate");return null;});
            until(() -> label("report-status").startsWith("Choose a valid date"));
            fx(() -> {
                assertTrue(((TableView<?>)node("report-days")).getItems().isEmpty());
                assertTrue(((Button)node("report-export")).isDisabled());return null;
            });
            exerciseDenseParking(backend);
            fx(() -> { click("dashboard-logout"); return null; });
            fx(() -> {
                assertEquals("", ((TextField) node("login-username")).getText());
                signIn("campus.staff", "Synthetic-ui-password!");
                return null;
            });
            until(() -> label("dashboard-counts").contains("Occupied: 1"));
            fx(() -> {
                assertEquals(1, ((ComboBox<?>) node("dashboard-locations")).getItems().size());
                assertFalse(((TabPane)node("dashboard-tabs")).getTabs().stream().anyMatch(tab -> tab.getText().equals("Vehicle history")));
                assertNull(node("vehicle-history-pane"));
                assertFalse(((TabPane)node("dashboard-tabs")).getTabs().stream().anyMatch(tab -> tab.getText().equals("Reports")));
                assertFalse(((TabPane)node("dashboard-tabs")).getTabs().stream().anyMatch(tab -> tab.getText().equals("Slot management")));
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
            backend.paymentRelease.countDown();backend.historyRelease.countDown();
            backend.fineRelease.countDown();
            fx(() -> { if (controller != null) controller.close(); if (stage != null) stage.close(); return null; });
            Platform.exit();
        }
    }

    private void exerciseDenseParking(FakeBackend backend) throws Exception {
        fx(() -> {backend.denseSlots=true;openDashboardTab("Parking slots");click("dashboard-refresh");return null;});
        until(() -> label("dashboard-counts").contains("Total: 70"));
        fx(() -> {
            assertEquals(70,slots().getItems().size());
            @SuppressWarnings("unchecked") var statuses=(ComboBox<String>)node("slot-status-filter");
            @SuppressWarnings("unchecked") var categories=(ComboBox<String>)node("slot-category-filter");
            statuses.setValue("Disabled");assertEquals(5,slots().getItems().size());
            slots().getSelectionModel().selectFirst();assertTrue(((Button)node("checkin-assign")).isDisabled());
            statuses.setValue("Overdue");assertEquals(2,slots().getItems().size());
            assertTrue(slots().getItems().stream().allMatch(ParkingSlot::overdue));
            statuses.setValue("All statuses");categories.setValue(VehicleCategory.LIGHT_FOUR_WHEELER.getDisplayName());
            assertEquals(20,slots().getItems().size());text("slot-search","c-05");
            assertEquals(1,slots().getItems().size());assertEquals("C-05",slots().getItems().getFirst().code());
            assertTrue(label("dashboard-counts").contains("Total: 70"));
            categories.getSelectionModel().selectFirst();text("slot-search","");
            return null;
        });
        capture("final-parking");
        fx(() -> {stage.setWidth(940);stage.setHeight(680);return null;});
        capture("final-parking-compact");
        fx(() -> {
            var action=node("checkin-assign");var bounds=action.localToScene(action.getBoundsInLocal());
            assertTrue(bounds.getWidth()>50 && bounds.getMaxX()<=stage.getScene().getWidth());
            assertTrue(bounds.getMaxY()<=stage.getScene().getHeight());
            var footer=node("dashboard-status");
            assertTrue(footer.localToScene(footer.getBoundsInLocal()).getMaxY()<=stage.getScene().getHeight());
            stage.setWidth(1136);stage.setHeight(839);backend.denseSlots=false;return null;
        });
    }

    private void openDashboardTab(String title) {
        var tabs=(TabPane)node("dashboard-tabs");tabs.getSelectionModel().select(tabs.getTabs().stream().filter(tab -> tab.getText().equals(title)).findFirst().orElseThrow());
        if(title.equals("Fines & waivers")) ((TitledPane)node("fine-info-toggle")).setExpanded(true);
    }
    private void openFineSection(int index) {((TabPane)node("fine-sections")).getSelectionModel().select(index);
        if(index==0) ((TitledPane)node("fine-info-toggle")).setExpanded(true);}
    private void text(String id,String value) {((TextInputControl)node(id)).setText(value);}
    private void switchUser(String name) throws Exception {
        fx(() -> {click("dashboard-logout");signIn(name,"Synthetic-ui-password!");return null;});
        until(() -> label("dashboard-counts").contains("Occupied: 1"));
        fx(() -> {openDashboardTab("Fines & waivers");return null;});
        until(() -> label("fine-status").contains("pending requests"));
    }
    private void exerciseFines(FakeBackend backend) throws Exception {
        fx(() -> {((ComboBox<?>)node("dashboard-locations")).getSelectionModel().select(0);return null;});
        until(() -> label("dashboard-counts").contains("Occupied: 1"));
        fx(() -> {openDashboardTab("Fines & waivers");return null;});
        until(() -> label("fine-status").contains("0 fines"));
        fx(() -> {assertNull(node("waiver-request"));text("fine-amount","500");click("fine-issue");return null;});
        until(() -> label("fine-status").contains("reason"));
        fx(() -> {text("fine-reason","Vehicle blocks the marked lane");backend.failFineOnce=true;click("fine-issue");return null;});
        until(() -> label("fine-status").contains("outcome is unconfirmed") && !((Button)node("fine-review-complete")).isDisabled());
        fx(() -> {
            assertTrue(((Button)node("fine-issue")).isDisabled());click("fine-review-complete");
            backend.holdFine=true;click("fine-issue");click("fine-issue");return null;
        });
        assertTrue(backend.fineStarted.await(10,TimeUnit.SECONDS));
        fx(() -> {assertTrue(((Button)node("dashboard-logout")).isDisabled());assertTrue(((Button)node("fine-issue")).isDisabled());return null;});
        backend.fineRelease.countDown();
        until(() -> label("fine-status").contains("Saved fine #801") && label("fine-details").contains("Due INR 500.00"));
        fx(() -> {assertEquals(2,backend.fineIssueCalls);assertTrue(label("fine-details").contains("Due INR 500.00"));return null;});
        capture("manual-fine");
        capture("fine-forms",1);
        awaitEmployeeRequest("300","Faded parking markings");
        capture("employee-waiver");
        switchUser("admin");
        fx(() -> {openFineSection(1);text("waiver-approval-amount","400");text("waiver-decision-reason","Review evidence");click("waiver-approve");return null;});
        until(() -> label("fine-status").contains("exceeds"));
        fx(() -> {text("waiver-approval-amount","200");text("waiver-decision-reason","Partial relief for faded markings");click("waiver-approve");return null;});
        until(() -> label("fine-status").contains("Saved waiver decision #901") && node("waiver-details") instanceof TextArea text && text.getText().contains("APPROVED"));
        fx(() -> {assertTrue(((TextArea)node("waiver-details")).getText().contains("APPROVED"));assertTrue(((Button)node("waiver-approve")).isDisabled());return null;});
        capture("admin-waiver-decision");
        capture("admin-waiver-details",1);
        awaitEmployeeRequest("100","Further reduction requested");
        switchUser("admin");
        fx(() -> {openFineSection(1);text("waiver-decision-reason","No additional supporting evidence");click("waiver-reject");return null;});
        until(() -> label("fine-status").contains("Saved waiver decision #902") && node("waiver-details") instanceof TextArea text && text.getText().contains("REJECTED"));
        fx(() -> {
            assertTrue(((TextArea)node("waiver-details")).getText().contains("REJECTED"));openFineSection(0);
            assertTrue(label("fine-details").contains("Original INR 500.00"));assertTrue(label("fine-details").contains("Waived INR 200.00"));
            assertTrue(label("fine-details").contains("Due INR 300.00"));openDashboardTab("Payments");return null;
        });
        until(() -> node("payment-target") instanceof ComboBox<?> choices && choices.getValue() instanceof PaymentTarget target && target.id()==801);
        fx(() -> {click("payment-submit");return null;});
        until(() -> label("payment-status").contains("Receipt #704"));
        fx(() -> {openDashboardTab("Fines & waivers");return null;});
        until(() -> label("fine-details").contains("Due INR 0.00"));
        fx(() -> {assertTrue(label("fine-details").contains("Paid INR 300.00"));assertEquals(2,backend.manualWaivers.size());return null;});
    }
    private void awaitEmployeeRequest(String amount,String reason) throws Exception {
        switchUser("campus.staff");
        fx(() -> {assertNull(node("waiver-approve"));text("waiver-request-amount",amount);text("waiver-request-reason",reason);click("waiver-request");return null;});
        until(() -> label("fine-status").contains("Saved waiver request") && node("waiver-details") instanceof TextArea text && text.getText().contains("PENDING"));
    }

    private void exerciseCheckoutViewport(String name,double width,double height,boolean mustScroll) throws Exception {
        fx(() -> {stage.setWidth(width);stage.setHeight(height);return null;});
        capture(name+"-top");
        fx(() -> {
            var scroll=(ScrollPane)node("application-scroll");
            if(mustScroll) {
                assertTrue(scroll.getContent().getLayoutBounds().getHeight()>scroll.getViewportBounds().getHeight(),
                        "Long checkout must create a scrollable page, not a clipped tab");
                javafx.event.Event.fireEvent(node("checkout-preview"),new javafx.scene.input.ScrollEvent(
                        javafx.scene.input.ScrollEvent.SCROLL,10,10,10,10,
                        false,false,false,false,false,false,0,-400,0,-400,
                        javafx.scene.input.ScrollEvent.HorizontalTextScrollUnits.NONE,0,
                        javafx.scene.input.ScrollEvent.VerticalTextScrollUnits.NONE,0,0,null));
            }
            return null;
        });
        if(mustScroll) until(() -> ((ScrollPane)node("application-scroll")).getVvalue()>0);
        capture(name+"-bottom",1);
        fx(() -> {assertReachable("checkout-confirm");return null;});
    }

    /** Firing a Button can bypass skin clipping; check the same geometry a user must reach. */
    private void assertReachable(String id) {
        stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
        Node target=node(id);assertNotNull(target,id+" missing");
        assertTrue(target.isVisible() && !target.isDisabled(),id+" must be enabled and visible");
        var bounds=target.localToScene(target.getBoundsInLocal());
        assertTrue(bounds.getWidth()>0 && bounds.getHeight()>0,id+" has no size");
        for(Node ancestor=target;ancestor!=null;ancestor=ancestor.getParent()) {
            if(ancestor.getClip()!=null) {
                var clip=ancestor.localToScene(ancestor.getClip().getBoundsInParent());
                assertTrue(clip.contains(bounds),id+" is clipped by "+ancestor.getClass().getSimpleName()
                        +": control="+bounds+", clip="+clip);
            }
        }
        assertTrue(bounds.getMinX()>=0 && bounds.getMinY()>=0
                && bounds.getMaxX()<=stage.getScene().getWidth() && bounds.getMaxY()<=stage.getScene().getHeight(),
                id+" is outside the visible window: "+bounds);
    }

    private Node node(String id) {
        // A scene change can be followed immediately by another test action before the next pulse.
        stage.getScene().getRoot().applyCss();
        return stage.getScene().lookup("#"+id);
    }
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
        capture(name,0);
    }
    private void capture(String name,double scrollPosition) throws Exception {
        fx(() -> {
            if (stage.getScene().getRoot() instanceof ScrollPane scroll) scroll.setVvalue(scrollPosition);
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
        volatile boolean block,denseSlots;
        volatile boolean rejectNext;
        volatile boolean holdWrite;
        volatile boolean rejectCheckoutOnce;
        volatile boolean holdCheckout;
        volatile int checkoutCalls;
        volatile boolean overstayMode;
        final CountDownLatch checkoutStarted = new CountDownLatch(1);
        final CountDownLatch checkoutRelease = new CountDownLatch(1);
        final java.util.Map<Long, ParkingBill> savedBills = new ConcurrentHashMap<>();
        final java.util.Map<String,PaymentReceipt> savedPayments=new ConcurrentHashMap<>();
        volatile PendingPayment pending;
        volatile boolean holdPayment,losePaymentResponseOnce,holdHistory;
        volatile int paymentCalls;
        volatile boolean failFineOnce,holdFine;
        volatile int fineIssueCalls;
        final CountDownLatch fineStarted=new CountDownLatch(1),fineRelease=new CountDownLatch(1);
        final java.util.Map<Long,FineRecord> manualFines=new ConcurrentHashMap<>();
        final java.util.Map<Long,WaiverRecord> manualWaivers=new ConcurrentHashMap<>();
        final CountDownLatch paymentStarted=new CountDownLatch(1),paymentRelease=new CountDownLatch(1);
        final CountDownLatch historyStarted=new CountDownLatch(1),historyRelease=new CountDownLatch(1),historyFinished=new CountDownLatch(1);
        final java.util.Set<Long> assigned = java.util.concurrent.ConcurrentHashMap.newKeySet();
        final CountDownLatch writeStarted = new CountDownLatch(1);
        final CountDownLatch writeRelease = new CountDownLatch(1);
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch finished = new CountDownLatch(1);
        final java.util.Map<Long,ManagedSlot> managedSlots=new ConcurrentHashMap<>();
        public List<ManagedSlot> managedSlots(AuthenticatedUser user,long site) {
            if(user.role()!=UserRole.ADMIN) throw new SecurityException();return List.copyOf(managedSlots.values());
        }
        public long addSlot(AuthenticatedUser user,long site,String code,VehicleCategory category) {
            if(user.role()!=UserRole.ADMIN) throw new SecurityException();
            String normalized=SlotManagementService.normalizeCode(code);
            managedSlots.put(8200L,new ManagedSlot(8200,normalized,category,true,"AVAILABLE",null));return 8200;
        }
        public void setSlotEnabled(AuthenticatedUser user,long site,long slot,boolean enabled) {
            if(user.role()!=UserRole.ADMIN) throw new SecurityException();var value=managedSlots.get(slot);
            managedSlots.put(slot,new ManagedSlot(slot,value.code(),value.category(),enabled,enabled ? "AVAILABLE" : "DISABLED",null));
        }
        public ParkingReport report(AuthenticatedUser user,ReportFilter filter) throws Exception {
            return new ReportService((actor,scope) -> {
                var days=new java.util.ArrayList<ParkingReport.Day>();
                var collections=new java.util.ArrayList<ParkingReport.Collection>();
                var current=new java.util.ArrayList<ParkingReport.Current>();
                for(long id:scope.locationId()==null ? new long[]{1,2} : new long[]{scope.locationId()}) {
                    String name=id==1 ? "Synthetic campus" : "Synthetic market";
                    for(var day=scope.from();!day.isAfter(scope.to());day=day.plusDays(1))
                        days.add(new ParkingReport.Day(day,id,name,2,1,1,new java.math.BigDecimal("100.00"),new java.math.BigDecimal("50.00"),new java.math.BigDecimal("40.00"),java.math.BigDecimal.ZERO));
                    collections.add(new ParkingReport.Collection(id,name,"PARKING","CASH",2,new java.math.BigDecimal("80.00")));
                    current.add(new ParkingReport.Current(id,name,70,45,20,5,2,new java.math.BigDecimal("100.00"),new java.math.BigDecimal("50.00"),1));
                }
                return new ParkingReport(scope,java.time.Instant.now(),days,collections,current);
            }).load(user,filter);
        }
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
            if(denseSlots) {
                var result=new java.util.ArrayList<ParkingSlot>();
                for(int kind=1;kind<=3;kind++) for(int i=1;i<=(kind==1 ? 40 : kind==2 ? 20 : 10);i++) {
                    int occupied=kind==1 ? 12 : kind==2 ? 6 : 2;
                    int disabled=kind==3 ? 1 : 2;
                    var state=i<=occupied ? ParkingSlot.Availability.OCCUPIED
                            : i<=occupied+disabled ? ParkingSlot.Availability.DISABLED : ParkingSlot.Availability.AVAILABLE;
                    result.add(new ParkingSlot(kind*100+i,(kind==1 ? "B-" : kind==2 ? "C-" : "H-")+String.format("%02d",i),
                            kind,VehicleCategory.values()[kind-1],state,kind==1 && i<=2));
                }
                return result;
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
        public PaymentWorkspace payments(AuthenticatedUser user,long location) {
            var bill=savedBills.get(location);
            var targets=new java.util.ArrayList<PaymentTarget>();
            if (bill!=null) {
                targets.add(new PaymentTarget(PaymentKind.PARKING,bill.billId(),location,
                        bill.sessionId(),bill.registrationNumber(),"Parking charge",bill.amount(),bill.paidAmount(),java.math.BigDecimal.ZERO,bill.outstandingAmount()));
                if(bill.overstayFine()!=null) { var fine=bill.overstayFine();targets.add(new PaymentTarget(PaymentKind.FINE,fine.fineId(),location,
                        bill.sessionId(),bill.registrationNumber(),"Overstay fine",fine.amount(),fine.paid(),fine.waived(),fine.outstanding())); }
            }
            for(var fine:manualFines.values()) if(fine.locationId()==location)
                targets.add(new PaymentTarget(PaymentKind.FINE,fine.id(),location,fine.sessionId(),fine.plate(),fine.reason(),fine.amount(),fine.paid(),fine.waived(),fine.outstanding()));
            return new PaymentWorkspace(targets,savedPayments.values().stream().filter(value -> value.locationId()==location)
                    .sorted(java.util.Comparator.comparingLong(PaymentReceipt::id).reversed()).toList(),java.util.Optional.ofNullable(pending));
        }
        public PaymentResult recordPayment(AuthenticatedUser user,long location,PaymentDraft draft) throws Exception {
            paymentCalls++;
            var existing=savedPayments.get(draft.requestKey());
            if (existing!=null) { pending=null; return new PaymentResult(existing.id(),java.util.Optional.of(existing),true,false); }
            pending=new PendingPayment(user.id(),location,draft);
            if(holdPayment) { paymentStarted.countDown();paymentRelease.await(10,TimeUnit.SECONDS); }
            if(draft.kind()==PaymentKind.FINE && manualFines.containsKey(draft.targetId())) {
                var fine=manualFines.get(draft.targetId());
                if(draft.amount().compareTo(fine.outstanding())>0) throw new PaymentException("Amount exceeds balance.");
                var receipt=new PaymentReceipt(701+savedPayments.size(),draft.kind(),fine.id(),location,"Synthetic Campus",fine.plate(),draft.amount(),draft.method(),draft.reference(),draft.requestKey(),user.id(),user.displayName(),java.time.Instant.now());
                manualFines.put(fine.id(),new FineRecord(fine.id(),fine.sessionId(),fine.locationId(),fine.plate(),fine.slotCode(),fine.kind(),fine.reason(),fine.amount(),fine.paid().add(draft.amount()),fine.waived(),fine.outstanding().subtract(draft.amount()),fine.issuedById(),fine.issuedBy(),fine.issuedAt()));
                savedPayments.put(draft.requestKey(),receipt);pending=null;return new PaymentResult(receipt.id(),java.util.Optional.of(receipt),false,false);
            }
            var bill=savedBills.get(location);
            var due=draft.kind()==PaymentKind.PARKING ? bill.outstandingAmount() : bill.overstayFine().outstanding();
            if (draft.amount().compareTo(due)>0) { pending=null;throw new PaymentException("Amount exceeds balance."); }
            var receipt=new PaymentReceipt(701+savedPayments.size(),draft.kind(),draft.targetId(),location,"Synthetic Market",bill.registrationNumber(),
                    draft.amount(),draft.method(),draft.reference(),draft.requestKey(),user.id(),user.displayName(),java.time.Instant.now());
            savedPayments.put(draft.requestKey(),receipt);
            var fine=bill.overstayFine();
            if(draft.kind()==PaymentKind.FINE) fine=new OverstayFine(fine.fineId(),fine.intervals(),fine.amount(),fine.paid().add(draft.amount()),fine.waived(),fine.outstanding().subtract(draft.amount()));
            savedBills.put(location,new ParkingBill(bill.billId(),bill.sessionId(),bill.locationId(),bill.slotId(),bill.locationName(),bill.slotCode(),
                    bill.registrationNumber(),bill.enteredAt(),bill.exitedAt(),bill.billedHours(),bill.hourlyRate(),bill.amount(),
                    draft.kind()==PaymentKind.PARKING ? bill.paidAmount().add(draft.amount()) : bill.paidAmount(),
                    draft.kind()==PaymentKind.PARKING ? bill.outstandingAmount().subtract(draft.amount()) : bill.outstandingAmount(),fine));
            if(losePaymentResponseOnce) { losePaymentResponseOnce=false;throw new java.sql.SQLException("Synthetic lost response","08S01"); }
            pending=null;
            return new PaymentResult(receipt.id(),java.util.Optional.of(receipt),false,false);
        }
        public VehicleHistory vehicleHistory(AuthenticatedUser user,String plate) throws Exception {
            if (user.role()!=UserRole.ADMIN) throw new SecurityException();
            if(holdHistory) { historyStarted.countDown();historyRelease.await(10,TimeUnit.SECONDS);historyFinished.countDown(); }
            var entry=java.time.Instant.parse("2026-10-19T06:00:00Z");
            return new VehicleHistory(plate,entry.plusSeconds(3600),List.of(new VehicleHistory.Visit(99,2,"Synthetic Market","MARKET", "Synthetic address", "B-01",
                    VehicleCategory.TWO_WHEELER,entry,entry.plusSeconds(1800),new java.math.BigDecimal("20.00"),"Synthetic staff","Synthetic staff",null,
                    502L,1,new java.math.BigDecimal("20.00"),java.math.BigDecimal.ZERO,new java.math.BigDecimal("20.00")),
                    new VehicleHistory.Visit(100,1,"Synthetic Campus","CAMPUS","Campus address","C-01",VehicleCategory.TWO_WHEELER,
                    entry,null,new java.math.BigDecimal("20.00"),"Synthetic staff",null,null,null,0,null,null,null)),List.of(),List.of(),List.of());
        }
        public FineWorkspace fines(AuthenticatedUser user,long location) {
            return new FineWorkspace(user.role(),List.of(new FineVisit(99,location,"MH12AB1234","C-01",java.time.Instant.parse("2026-10-19T06:00:00Z"),null)),
                    manualFines.values().stream().filter(value -> value.locationId()==location).toList(),manualWaivers.values().stream().filter(value -> value.locationId()==location)
                    .map(value -> new WaiverRecord(value.id(),value.fineId(),value.sessionId(),value.locationId(),value.plate(),value.requestedAmount(),value.requestReason(),value.requestedById(),value.requestedBy(),value.requestedAt(),value.status(),value.approvedAmount(),value.decidedById(),value.decidedBy(),value.decidedAt(),value.decisionReason(),manualFines.get(value.fineId()).outstanding()))
                    .sorted(java.util.Comparator.comparingLong(WaiverRecord::id).reversed()).toList());
        }
        public FineActionResult issueFine(AuthenticatedUser user,long location,long session,java.math.BigDecimal amount,String reason) throws Exception {
            validateFine(amount,reason);fineIssueCalls++;
            if(failFineOnce) {failFineOnce=false;throw new java.sql.SQLException("Synthetic unconfirmed fine","08S01");}
            if(holdFine) {fineStarted.countDown();fineRelease.await(10,TimeUnit.SECONDS);}
            manualFines.put(801L,new FineRecord(801,session,location,"MH12AB1234","C-01","MANUAL",reason,amount.setScale(2),java.math.BigDecimal.ZERO,java.math.BigDecimal.ZERO,amount.setScale(2),user.id(),user.displayName(),java.time.Instant.now()));
            return new FineActionResult(801,false);
        }
        public FineActionResult requestWaiver(AuthenticatedUser user,long location,long fine,java.math.BigDecimal amount,String reason) throws Exception {
            if(user.role()!=UserRole.EMPLOYEE) throw new SecurityException();validateFine(amount,reason);
            if(amount.compareTo(manualFines.get(fine).outstanding())>0) throw new FineException("Requested waiver exceeds unpaid amount.");
            long id=901+manualWaivers.size();manualWaivers.put(id,new WaiverRecord(id,fine,99,location,"MH12AB1234",amount.setScale(2),reason,user.id(),user.displayName(),java.time.Instant.now(),"PENDING",java.math.BigDecimal.ZERO,null,null,null,null,manualFines.get(fine).outstanding()));
            return new FineActionResult(id,false);
        }
        public FineActionResult decideWaiver(AuthenticatedUser user,long location,long waiverId,boolean approve,java.math.BigDecimal amount,String reason) throws Exception {
            if(user.role()!=UserRole.ADMIN) throw new SecurityException();var waiver=manualWaivers.get(waiverId);var fine=manualFines.get(waiver.fineId());
            if(approve && (amount.compareTo(waiver.requestedAmount())>0 || amount.compareTo(fine.outstanding())>0)) throw new FineException("Approval exceeds requested or unpaid amount.");
            if(reason.isBlank()) throw new IllegalArgumentException("Enter a reason.");
            manualWaivers.put(waiverId,new WaiverRecord(waiverId,waiver.fineId(),waiver.sessionId(),location,waiver.plate(),waiver.requestedAmount(),waiver.requestReason(),waiver.requestedById(),waiver.requestedBy(),waiver.requestedAt(),approve ? "APPROVED" : "REJECTED",amount.setScale(2),user.id(),user.displayName(),java.time.Instant.now(),reason,fine.outstanding().subtract(amount)));
            manualFines.put(fine.id(),new FineRecord(fine.id(),fine.sessionId(),location,fine.plate(),fine.slotCode(),fine.kind(),fine.reason(),fine.amount(),fine.paid(),fine.waived().add(amount).setScale(2),fine.outstanding().subtract(amount).setScale(2),fine.issuedById(),fine.issuedBy(),fine.issuedAt()));
            return new FineActionResult(waiverId,false);
        }
        private void validateFine(java.math.BigDecimal amount,String reason) {
            if(amount.signum()<=0 || amount.scale()>2) throw new IllegalArgumentException("Enter a positive amount with at most two decimal places.");
            if(reason.isBlank()) throw new IllegalArgumentException("Enter a reason.");
        }
        public void setPassword(String owner, char[] secret, String account, char[] first, char[] second) {
            assertEquals("admin", account);
            assertArrayEquals(first, second);
        }
    }
}
