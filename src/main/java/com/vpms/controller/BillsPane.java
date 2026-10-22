package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.VpmsBackend;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import java.math.BigDecimal;
import java.util.function.Function;

public final class BillsPane extends VBox {
    private final VpmsBackend backend;
    private final AuthenticatedUser actor;
    private final BackgroundTasks tasks;
    private final TableView<ParkingBill> table = new TableView<>();
    private final TextArea details = new TextArea();
    private final Label status = new Label("Select a parking location.");
    private final Label summary = new Label();
    private final Button refresh = new Button("Refresh bills");
    private final Button collect = new Button("Collect payment");
    private java.util.function.Consumer<ParkingBill> collectPayment = bill -> { };
    private ParkingLocation location;
    private long request;
    private long preferredBill = -1;

    public BillsPane(VpmsBackend backend, AuthenticatedUser actor, BackgroundTasks tasks) {
        super(8);
        this.backend = backend; this.actor = actor; this.tasks = tasks;
        setId("bills-pane");
        table.setId("bills-table");
        Ui.fitRows(table,6,10); table.setPrefWidth(430); table.setMinWidth(300);
        table.setPlaceholder(new Label("No bills for this location."));
        column("Bill #", bill -> Long.toString(bill.billId()));
        column("Vehicle", ParkingBill::registrationNumber);
        column("Total INR", bill -> BillText.money(bill.totalCharges()));
        column("Due INR", bill -> BillText.money(bill.totalOutstanding()));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        details.setId("bill-details");
        details.setEditable(false); details.setWrapText(true); details.setPrefRowCount(10);
        details.setPrefWidth(430); details.setMinWidth(300);
        details.visibleProperty().bind(details.textProperty().isNotEmpty());
        details.managedProperty().bind(details.visibleProperty());
        table.getSelectionModel().selectedItemProperty().addListener((observable, old, bill) -> {
            collect.setDisable(bill==null || bill.totalOutstanding().signum()==0);
            details.setText(bill == null ? "" : BillText.format(bill));
            summary.setText(bill == null ? "" : "Bill #" + bill.billId() + " • " + bill.registrationNumber()
                    + " • Parking + overstay INR " + BillText.money(bill.totalCharges())
                    + " • Outstanding INR " + BillText.money(bill.totalOutstanding()));
        });
        refresh.setId("bills-refresh");
        collect.setId("bill-collect-payment"); collect.setDisable(true);
        collect.setOnAction(event -> { if (table.getSelectionModel().getSelectedItem()!=null)
            collectPayment.accept(table.getSelectionModel().getSelectedItem()); });
        refresh.setOnAction(event -> refresh());
        status.setId("bills-status"); status.setWrapText(true);
        summary.setId("bill-summary"); summary.setWrapText(true);
        Label help = new Label("Select a bill to review its charges or collect payment.");
        help.setWrapText(true);help.getStyleClass().add("muted");
        HBox body = new HBox(16, table, details);
        HBox.setHgrow(table, Priority.ALWAYS); HBox.setHgrow(details, Priority.ALWAYS);
        getChildren().addAll(help, new HBox(10,refresh,collect), status, summary, body);
    }

    public void onCollectPayment(java.util.function.Consumer<ParkingBill> action) { collectPayment=action; }

    private void column(String name, Function<ParkingBill, String> value) {
        TableColumn<ParkingBill, String> column = new TableColumn<>(name);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        table.getColumns().add(column);
    }

    public void setLocation(ParkingLocation location) {
        this.location = location;
        request++;
        preferredBill = -1;
        table.getItems().clear(); details.clear(); summary.setText("");
        refresh.setDisable(location == null);
        status.setText(location == null ? "Select a parking location." : "Open this tab or refresh to load bills.");
    }

    public void showReceipt(ParkingLocation location, CheckoutResult result) {
        setLocation(location);
        preferredBill = result.billId();
        result.bill().ifPresent(bill -> {
            table.getItems().setAll(bill);
            table.getSelectionModel().select(bill);
        });
        status.setText("Checkout confirmed. Saved bill #" + result.billId() + ". Loading current balances…");
    }

    public void refresh() {
        if (location == null) return;
        long version = ++request;
        long locationId = location.id();
        long selected = table.getSelectionModel().getSelectedItem() == null ? preferredBill
                : table.getSelectionModel().getSelectedItem().billId();
        refresh.setDisable(true);
        status.setText("Loading saved parking bills…");
        tasks.submit(() -> backend.bills(actor, locationId), bills -> {
            if (version != request) return;
            refresh.setDisable(false);
            table.getItems().setAll(bills);
            BigDecimal due = bills.stream().map(ParkingBill::totalOutstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
            status.setText(bills.size() + " parking bills • Outstanding parking + overstay: INR " + BillText.money(due));
            if (!bills.isEmpty()) table.getSelectionModel().select(bills.stream()
                    .filter(bill -> bill.billId() == selected).findFirst().orElse(bills.getFirst()));
            else details.clear();
        }, failure -> {
            if (version != request) return;
            refresh.setDisable(false);
            table.getItems().clear(); details.clear();
            status.setText(preferredBill > 0
                    ? "Checkout is confirmed as bill #" + preferredBill
                            + ". Bill details are unavailable; check the connection and refresh."
                    : "Could not load bills. Check the connection and your location access, then refresh.");
        });
    }
}
