package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.VpmsBackend;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.function.Function;

public final class VehicleHistoryPane extends VBox {
    private final TextField plate=new TextField();
    private final Button search=new Button("Search vehicle");
    private final Label status=new Label("Search a full license plate to see its visits across every location.");
    private final TableView<VehicleHistory.Visit> visits=new TableView<>();
    private final TextArea details=new TextArea();
    private VehicleHistory history;
    private long request;

    public VehicleHistoryPane(VpmsBackend backend, AuthenticatedUser actor, BackgroundTasks tasks) {
        super(10);
        if (actor.role()!=UserRole.ADMIN) throw new SecurityException("Admin only.");
        setId("vehicle-history-pane");
        plate.setId("history-plate"); plate.setPromptText("License plate, e.g. MH 12 AB 1234"); plate.setPrefWidth(310);
        search.setId("history-search"); Button clear=new Button("Clear"); clear.setId("history-clear");
        status.setId("history-status"); status.setWrapText(true);
        visits.setId("history-visits"); Ui.fitRows(visits,3,6);
        visits.setPlaceholder(new Label("No visits to display."));
        column("Location",value -> value.locationName()+" ("+value.locationCode()+")");
        column("Slot",VehicleHistory.Visit::slot); column("Entry IST",value -> BillText.time(value.entry()));
        column("Exit IST",value -> value.exit()==null ? "Still parked" : BillText.time(value.exit()));
        column("Status",value -> VehicleHistoryText.status(history,value));
        visits.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        details.setId("history-details"); details.setEditable(false); details.setWrapText(true); details.setPrefRowCount(9);
        details.visibleProperty().bind(details.textProperty().isNotEmpty());
        details.managedProperty().bind(details.visibleProperty());
        visits.getSelectionModel().selectedItemProperty().addListener((observable,old,selected) -> {
            details.setText(selected==null || history==null ? "" : VehicleHistoryText.format(history,selected));
        });
        clear.setOnAction(event -> {
            request++; history=null; plate.clear(); visits.getItems().clear(); details.clear(); search.setDisable(false);
            status.setText("Search a full license plate to see its visits across every location.");
        });
        search.setOnAction(event -> {
            String normalized;
            try { normalized=Vehicle.normalizeRegistration(plate.getText()); }
            catch (IllegalArgumentException failure) {
                request++; history=null; visits.getItems().clear(); details.clear(); status.setText(failure.getMessage()); return;
            }
            long version=++request;
            history=null; visits.getItems().clear(); details.clear(); search.setDisable(true);
            status.setText("Searching "+normalized+" across all locations…");
            tasks.submit(() -> backend.vehicleHistory(actor,normalized), result -> {
                if (version!=request) return;
                search.setDisable(false); history=result; plate.setText(result.plate()); visits.getItems().setAll(result.visits());
                var active=result.visits().stream().filter(value -> value.exit()==null).findFirst();
                status.setText(result.visits().isEmpty() ? "No parking history found for "+result.plate()+"."
                        : result.plate()+" • "+result.visits().size()+" visits across "
                        +result.visits().stream().map(VehicleHistory.Visit::locationId).distinct().count()+" locations. "
                        +active.map(value -> "Currently parked at "+value.locationName()+", slot "+value.slot()+".").orElse("No active visit."));
                if (!result.visits().isEmpty()) visits.getSelectionModel().selectFirst();
            }, failure -> {
                if (version!=request) return;
                search.setDisable(false); history=null; visits.getItems().clear(); details.clear();
                status.setText(failure instanceof SecurityException ? "Admin access is no longer available. Sign in again."
                        : "Could not load vehicle history. Check the connection and retry.");
            });
        });
        plate.setOnAction(event -> { if (!search.isDisabled()) search.fire(); });
        Label help=new Label("Search a plate across all locations. Select a visit to view its full history."); help.setWrapText(true);help.getStyleClass().add("muted");
        getChildren().addAll(help,new HBox(10,plate,search,clear),status,visits,details);
    }
    private void column(String title, Function<VehicleHistory.Visit,String> value) {
        TableColumn<VehicleHistory.Visit,String> column=new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue()))); visits.getColumns().add(column);
    }
}
