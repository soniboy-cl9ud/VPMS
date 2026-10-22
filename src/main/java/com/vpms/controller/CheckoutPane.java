package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.CheckoutException;
import com.vpms.service.VpmsBackend;
import javafx.beans.property.BooleanProperty;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import java.util.function.BiConsumer;

public final class CheckoutPane extends VBox {
    private final VpmsBackend backend;
    private final AuthenticatedUser actor;
    private final BackgroundTasks tasks;
    private final BooleanProperty writing;
    private final Label details = new Label("Select an OCCUPIED slot to review its parked vehicle.");
    private final Label status = new Label();
    private final Button confirm = new Button("Confirm checkout");
    private CheckoutPreview preview;
    private ParkingLocation location;
    private long request;

    public CheckoutPane(VpmsBackend backend, AuthenticatedUser actor, BackgroundTasks tasks, BooleanProperty writing,
                        BiConsumer<ParkingLocation, CheckoutResult> completed, Runnable refreshAfterFailure) {
        super(12);
        this.backend = backend; this.actor = actor; this.tasks = tasks; this.writing = writing;
        Label title = new Label("Checkout");
        title.getStyleClass().add("section-title");
        details.setId("checkout-preview"); details.setWrapText(true);
        details.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        status.setId("checkout-status"); status.setWrapText(true);
        status.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        confirm.setId("checkout-confirm"); confirm.setDisable(true);
        getChildren().addAll(title, details, confirm, status);
        writing.addListener((observable, old, value) -> updateButton());
        confirm.setOnAction(event -> {
            if (preview == null || location == null || writing.get()) return;
            CheckoutPreview selected = preview;
            ParkingLocation selectedLocation = location;
            writing.set(true);
            status.setText("Checking out " + selected.visit().registrationNumber() + "…");
            status.getStyleClass().remove("error");
            tasks.submit(() -> backend.checkOut(actor, selectedLocation.id(), selected.visit().slotId(),
                    selected.visit().sessionId()), result -> {
                writing.set(false);
                preview = null;
                updateButton();
                status.setText((result.recoveredExistingBill() ? "Existing checkout recovered. " : "Checkout complete. ")
                        + "Bill #" + result.billId() + ". "
                        + result.bill().map(bill -> "Parking charge INR " + BillText.money(bill.amount())
                                + "; overstay fine INR " + BillText.money(bill.overstayFine() == null
                                        ? java.math.BigDecimal.ZERO : bill.overstayFine().amount())
                                + "; combined outstanding INR " + BillText.money(bill.totalOutstanding()) + ".")
                                .orElse("Open Parking bills and refresh to view the saved charge."));
                completed.accept(selectedLocation, result);
            }, failure -> {
                writing.set(false);
                preview = null;
                updateButton();
                status.getStyleClass().add("error");
                status.setText(failure instanceof CheckoutException ? failure.getMessage()
                        : failure instanceof SecurityException ? "Your access has changed. Sign in again."
                        : "Checkout could not be confirmed. Refresh Parking bills and the slot before retrying; "
                                + "checkout may have completed.");
                refreshAfterFailure.run();
            });
        });
    }

    public void clearStatus() { status.setText(""); }

    public void select(ParkingLocation location, ParkingSlot slot) {
        this.location = location;
        long version = ++request;
        preview = null;
        updateButton();
        details.setText("Select an OCCUPIED slot to review its parked vehicle.");
        if (location == null || slot == null || slot.availability() != ParkingSlot.Availability.OCCUPIED) return;
        status.setText(""); status.getStyleClass().remove("error");
        details.setText("Loading parked vehicle…");
        tasks.submit(() -> backend.checkoutPreview(actor, location.id(), slot.id()), loaded -> {
            if (version != request) return;
            preview = loaded;
            var visit = loaded.visit();
            details.setText("Vehicle: " + visit.registrationNumber() + "\nSlot: " + visit.slotCode()
                    + "\nEntry: " + BillText.time(visit.enteredAt())
                    + "\nRate/hour: INR " + BillText.money(visit.hourlyRate())
                    + "\nStarted hours: " + loaded.billedHours()
                    + "\nEstimated parking charge: INR " + BillText.money(loaded.estimatedAmount())
                    + "\n" + overstayText(loaded)
                    + "\nEstimated parking + overstay: INR " + BillText.money(loaded.estimatedTotal())
                    + "\n\nFinal charges are calculated at checkout. Started hours round up.");
            updateButton();
        }, failure -> {
            if (version != request) return;
            details.setText(failure instanceof CheckoutException ? failure.getMessage()
                    : "Could not load the active visit. Refresh and check your location access.");
        });
    }

    private void updateButton() { confirm.setDisable(preview == null || writing.get()); }

    private static String overstayText(CheckoutPreview preview) {
        var terms = preview.visit().overstayTerms();
        if (terms == null) return "Overstay policy: exempt (visit began before policy installation).";
        return "Stay limit: " + terms.maximumHours() + " hours"
                + "\nOverstay: INR " + BillText.money(terms.finePerInterval())
                + (terms.intervalMinutes() == 60 ? " per started extra hour"
                        : " per started extra " + terms.intervalMinutes() + "-minute interval")
                + "\n" + (preview.overstayIntervals() > 0 ? "OVERDUE • " : "")
                + "Estimated overstay fine: INR " + BillText.money(preview.estimatedFine())
                + " (" + preview.overstayIntervals() + " intervals)";
    }
}
