package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.VpmsBackend;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.concurrent.Callable;
import java.util.function.Function;

public final class SlotManagementPane extends VBox {
    private final VpmsBackend backend;
    private final AuthenticatedUser actor;
    private final BackgroundTasks tasks;
    private final BooleanProperty writing;
    private final Runnable changed;
    private final TableView<ManagedSlot> table=new TableView<>();
    private final TextField code=new TextField();
    private final ComboBox<VehicleCategory> category=new ComboBox<>();
    private final Label status=new Label("Select a parking location.");
    private final Label details=new Label("Select a slot to change its maintenance setting.");
    private final Button add=new Button("Add slot"),enable=new Button("Enable selected slot"),
            disable=new Button("Disable selected slot"),refresh=new Button("Refresh slot settings");
    private ParkingLocation location;
    private boolean loading=true;
    private long version;

    public SlotManagementPane(VpmsBackend backend,AuthenticatedUser actor,BackgroundTasks tasks,
                              BooleanProperty writing,Runnable changed) {
        super(12);this.backend=backend;this.actor=actor;this.tasks=tasks;this.writing=writing;this.changed=changed;
        if(actor.role()!=UserRole.ADMIN) throw new SecurityException("Admin access required.");
        setId("slot-management-pane");table.setId("managed-slots");status.setId("slot-admin-status");
        code.setId("slot-admin-code");code.setPromptText("Slot code, e.g. C-05");
        category.setId("slot-admin-category");category.getItems().setAll(VehicleCategory.values());
        category.getSelectionModel().select(VehicleCategory.LIGHT_FOUR_WHEELER);
        add.setId("slot-admin-add");enable.setId("slot-admin-enable");disable.setId("slot-admin-disable");
        refresh.setId("slot-admin-refresh");details.setId("slot-admin-details");
        status.setWrapText(true);details.setWrapText(true);
        column("Slot",ManagedSlot::code);column("Vehicle category",value -> value.category().getDisplayName());
        column("Enabled",value -> value.enabled() ? "Yes" : "No");column("Availability",ManagedSlot::availability);
        column("Current vehicle",value -> value.plate()==null ? "—" : value.plate());
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPrefHeight(260);table.setPlaceholder(new Label("No slots at this location. Add the first one below."));
        table.getSelectionModel().selectedItemProperty().addListener((observable,old,value) -> {
            details.setText(value==null ? "Select a slot to change its maintenance setting."
                    : value.code()+" • "+(value.enabled() ? "Enabled" : "Disabled for new entries")
                    +(value.plate()==null ? "" : " • Vehicle "+value.plate()+" remains parked; checkout is still available."));
            controls();
        });
        refresh.setOnAction(event -> refresh());
        add.setOnAction(event -> {
            if(writing.get() || loading || location==null) return;
            var target=location;String input=code.getText();var selected=category.getValue();
            save(() -> backend.addSlot(actor,target.id(),input,selected),() -> code.clear());
        });
        enable.setOnAction(event -> setEnabled(true));disable.setOnAction(event -> setEnabled(false));
        writing.addListener((observable,old,value) -> controls());
        Label explanation=new Label("Add slots to the selected location. Disabled slots cannot accept new entries. "
                +"An existing vehicle stays parked until checkout. Slot codes and categories stay fixed to preserve history.");
        explanation.setWrapText(true);
        getChildren().addAll(explanation,refresh,table,details,new HBox(12,enable,disable),
                new Separator(),new Label("Add a parking slot"),code,category,add,status);
        controls();
    }
    private void column(String title,Function<ManagedSlot,String> text) {
        TableColumn<ManagedSlot,String> column=new TableColumn<>(title);
        column.setCellValueFactory(value -> new ReadOnlyStringWrapper(text.apply(value.getValue())));
        table.getColumns().add(column);
    }
    public void setLocation(ParkingLocation value) {
        ++version;location=value;loading=true;table.getItems().clear();code.clear();
        status.setText(value==null ? "Select a parking location." : "Open Slot management to load settings.");controls();
    }
    public void refresh() { load("Slot settings loaded."); }
    private void load(String notice) {
        if(location==null || writing.get()) return;
        long request=++version;long site=location.id();loading=true;table.getItems().clear();controls();
        status.setText("Loading slot settings…");
        tasks.submit(() -> backend.managedSlots(actor,site),result -> {
            if(request!=version) return;
            loading=false;table.getItems().setAll(result);status.setText(notice+" Total slots: "+result.size()+".");controls();
        },failure -> {
            if(request!=version) return;
            loading=true;status.setText(failure instanceof SecurityException ? "Admin access changed. Sign in again."
                    : "Could not load settings. Check the database update and connection, then Refresh.");controls();
        });
    }
    private void setEnabled(boolean enabled) {
        var selected=table.getSelectionModel().getSelectedItem();
        if(writing.get() || loading || location==null || selected==null) return;
        long site=location.id();
        save(() -> {backend.setSlotEnabled(actor,site,selected.id(),enabled);return selected.id();},() -> {});
    }
    private void save(Callable<Long> work,Runnable success) {
        writing.set(true);status.setText("Saving slot settings…");
        tasks.submit(work,result -> {
            writing.set(false);success.run();changed.run();load("Saved. Slot #"+result+".");
        },failure -> {
            writing.set(false);
            String message=failure instanceof IllegalArgumentException ? failure.getMessage()
                    : failure instanceof SecurityException ? "Admin access changed. Sign in again."
                    : "Change could not be confirmed. Refresh and review before retrying. "
                    +"Adding the same code and category reuses that slot; enable/disable saves the chosen setting.";
            load(message);
        });
    }
    private void controls() {
        boolean blocked=writing.get() || loading || location==null;
        table.setDisable(blocked);code.setDisable(blocked);category.setDisable(blocked);add.setDisable(blocked);
        refresh.setDisable(writing.get() || location==null);
        var selected=table.getSelectionModel().getSelectedItem();
        enable.setDisable(blocked || selected==null || selected.enabled());
        disable.setDisable(blocked || selected==null || !selected.enabled());
    }
}
