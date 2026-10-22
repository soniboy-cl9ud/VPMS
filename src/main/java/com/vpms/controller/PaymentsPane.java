package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.PaymentException;
import com.vpms.service.VpmsBackend;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.Function;

public final class PaymentsPane extends VBox {
    private final VpmsBackend backend;
    private final AuthenticatedUser actor;
    private final BackgroundTasks tasks;
    private final BooleanProperty writing;
    private final Runnable changed;
    private final ComboBox<PaymentTarget> targets=new ComboBox<>();
    private final TextField amount=new TextField();
    private final ComboBox<PaymentMethod> method=new ComboBox<>();
    private final TextField reference=new TextField();
    private final Label balance=new Label();
    private final Label status=new Label("Select a location.");
    private final Button pay=new Button("Record payment");
    private final Button refresh=new Button("Refresh payments");
    private final TableView<PaymentReceipt> receipts=new TableView<>();
    private final TextArea receipt=new TextArea();
    private ParkingLocation location;
    private PendingPayment pending;
    private long request, preferredReceipt=-1, preferredTarget=-1;
    private PaymentKind preferredKind=PaymentKind.PARKING;
    private boolean loading;
    private String notice="";

    public PaymentsPane(VpmsBackend backend, AuthenticatedUser actor, BackgroundTasks tasks, BooleanProperty writing, Runnable changed) {
        super(10);
        this.backend=backend; this.actor=actor; this.tasks=tasks; this.writing=writing; this.changed=changed;
        setId("payments-pane");
        targets.setId("payment-target"); targets.setMaxWidth(Double.MAX_VALUE);
        amount.setId("payment-amount"); amount.setPromptText("Amount INR"); amount.setPrefWidth(110);
        method.setId("payment-method"); method.getItems().setAll(PaymentMethod.values()); method.setValue(PaymentMethod.CASH);
        reference.setId("payment-reference"); reference.setPromptText("Required for UPI / Card"); reference.setPrefWidth(210);
        pay.setId("payment-submit"); refresh.setId("payments-refresh");
        status.setId("payment-status"); status.setWrapText(true); balance.setId("payment-balance"); balance.setWrapText(true);
        targets.valueProperty().addListener((observable, old, selected) -> {
            if (pending==null && selected!=null) {
                amount.setText(selected.outstanding().toPlainString());
                if (!loading) { preferredKind=selected.kind(); preferredTarget=selected.id(); }
            }
            balance.setText(selected==null ? "No outstanding charge selected." : selected.description()
                    + " • Original INR " + BillText.money(selected.amount()) + " • Paid INR " + BillText.money(selected.paid())
                    + " • Waived INR " + BillText.money(selected.waived()) + " • Due INR " + BillText.money(selected.outstanding()));
            controls();
        });
        writing.addListener((observable, old, value) -> controls());
        refresh.setOnAction(event -> refresh()); pay.setOnAction(event -> submit());
        receipts.setId("payment-receipts"); Ui.fitRows(receipts,4,7); receipts.setMinWidth(300); receipts.setPrefWidth(450);
        column("Receipt #", value -> Long.toString(value.id())); column("Vehicle", PaymentReceipt::plate);
        column("For", value -> value.kind()+" #"+value.targetId()); column("INR", value -> BillText.money(value.amount()));
        receipts.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        receipts.setPlaceholder(new Label("No recorded payments at this location."));
        receipt.setId("payment-receipt-details"); receipt.setEditable(false); receipt.setWrapText(true); receipt.setPrefRowCount(8); receipt.setMinWidth(300); receipt.setPrefWidth(400);
        receipt.visibleProperty().bind(receipt.textProperty().isNotEmpty());
        receipt.managedProperty().bind(receipt.visibleProperty());
        receipts.getSelectionModel().selectedItemProperty().addListener((observable, old, selected) -> {
            if (selected!=null) receipt.setText(ReceiptText.format(selected));
        });
        HBox form=new HBox(10, field("Amount INR", amount),field("Method", method),field("Payment reference", reference),new VBox(new Label(" "),pay));
        HBox.setHgrow(form.getChildren().get(2), Priority.ALWAYS);
        HBox evidence=new HBox(14,receipts,receipt); HBox.setHgrow(receipts,Priority.ALWAYS); HBox.setHgrow(receipt,Priority.ALWAYS);
        Label help=new Label("Record a full or partial collection. Parking and fines have separate receipts."); help.setWrapText(true);help.getStyleClass().add("muted");
        getChildren().addAll(help,refresh,status,new Label("Charge to pay"),targets,balance,form,evidence);
        controls();
    }
    private static VBox field(String label, javafx.scene.Node control) { return new VBox(5,new Label(label),control); }
    private void column(String name, Function<PaymentReceipt,String> value) {
        TableColumn<PaymentReceipt,String> column=new TableColumn<>(name);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue()))); receipts.getColumns().add(column);
    }
    private void controls() {
        boolean frozen=writing.get() || loading || pending!=null;
        targets.setDisable(frozen); amount.setDisable(frozen); method.setDisable(frozen); reference.setDisable(frozen);
        refresh.setDisable(writing.get() || loading || location==null);
        pay.setDisable(writing.get() || loading || location==null
                || (pending!=null ? pending.locationId()!=location.id() : targets.getValue()==null || targets.getValue().outstanding().signum()<=0));
        pay.setText(pending==null ? "Record payment" : "Resolve / retry same payment");
    }
    public void setLocation(ParkingLocation location) {
        this.location=location; request++; pending=null; preferredTarget=-1; preferredReceipt=-1; loading=false; notice="";
        targets.getItems().clear(); receipts.getItems().clear(); receipt.clear(); amount.clear(); reference.clear(); balance.setText("");
        status.setText(location==null ? "Select a parking location." : "Open Payments to load charges and receipts."); controls();
    }
    public void selectBill(ParkingBill bill) {
        preferredKind=PaymentKind.PARKING; preferredTarget=bill.billId();
        if (bill.outstandingAmount().signum()==0 && bill.overstayFine()!=null && bill.overstayFine().outstanding().signum()>0) {
            preferredKind=PaymentKind.FINE; preferredTarget=bill.overstayFine().fineId();
        }
    }
    public void refresh() {
        if (location==null || writing.get()) return;
        long version=++request; long locationId=location.id(); loading=true; controls();
        status.setText(notice.isEmpty() ? "Loading balances and receipts…" : notice+" Loading balances…");
        tasks.submit(() -> backend.payments(actor,locationId), workspace -> {
            if (version!=request) return;
            pending=workspace.pending().orElse(null);
            targets.getItems().setAll(workspace.targets().stream().filter(value -> value.outstanding().signum()>0
                    || pending!=null && pending.draft().kind()==value.kind() && pending.draft().targetId()==value.id()).toList());
            var preferred=targets.getItems().stream().filter(value -> pending!=null
                    ? value.kind()==pending.draft().kind() && value.id()==pending.draft().targetId()
                    : value.kind()==preferredKind && value.id()==preferredTarget).findFirst();
            targets.setValue(preferred.orElse(preferredTarget>0 || pending!=null || targets.getItems().isEmpty()
                    ? null : targets.getItems().getFirst()));
            if (pending==null) {
                var selected=targets.getValue();
                amount.setText(selected==null ? "" : selected.outstanding().toPlainString());
                if (selected!=null && preferredTarget<0) { preferredKind=selected.kind(); preferredTarget=selected.id(); }
            }
            if (pending!=null) {
                var draft=pending.draft(); amount.setText(draft.amount().toPlainString()); method.setValue(draft.method());
                reference.setText(draft.reference()==null ? "" : draft.reference());
            }
            receipts.getItems().setAll(workspace.receipts());
            if (!workspace.receipts().isEmpty()) receipts.getSelectionModel().select(workspace.receipts().stream()
                    .filter(value -> value.id()==preferredReceipt).findFirst().orElse(workspace.receipts().getFirst()));
            status.setText((notice.isEmpty() ? "" : notice+" ") + (pending==null
                    ? targets.getItems().size()+" unpaid charges • "+workspace.receipts().size()+" receipts."
                    : pending.locationId()==locationId ? "Unconfirmed payment saved. Resolve / retry uses the same request; details are locked."
                    : "Unconfirmed payment belongs to location #"+pending.locationId()+". Select that location to resolve it."));
            loading=false; controls();
        }, failure -> {
            if (version!=request) return;
            loading=false; targets.getItems().clear(); receipts.getItems().clear(); receipt.clear();
            status.setText((notice.isEmpty() ? "" : notice+" ")+"Could not load payments. Check connection, access and local recovery files, then refresh."); controls();
        });
    }
    private void submit() {
        if (pay.isDisabled()) return;
        PaymentDraft draft;
        try {
            draft=pending==null ? new PaymentDraft(UUID.randomUUID().toString(),targets.getValue().kind(),targets.getValue().id(),
                    new BigDecimal(amount.getText().trim()),method.getValue(),reference.getText()) : pending.draft();
        } catch (IllegalArgumentException failure) {
            status.setText(failure instanceof NumberFormatException ? "Enter a valid amount, for example 50.00." : failure.getMessage()); return;
        }
        long locationId=location.id(); pending=new PendingPayment(actor.id(),locationId,draft); writing.set(true);
        status.setText("Recording payment…");
        tasks.submit(() -> backend.recordPayment(actor,locationId,draft), result -> {
            writing.set(false); pending=null; preferredReceipt=result.receiptId(); amount.clear(); reference.clear(); method.setValue(PaymentMethod.CASH);
            result.receipt().ifPresent(value -> receipt.setText(ReceiptText.format(value)));
            notice=(result.recovered() ? "Existing payment recovered. " : "Payment recorded. ")+"Receipt #"+result.receiptId()+"."
                    +(result.journalCleanupRequired() ? " Saved recovery data still needs reconciliation; refresh and resolve it before another payment." : "");
            status.setText(notice); changed.run(); refresh();
        }, failure -> {
            writing.set(false);
            notice=failure instanceof PaymentException || failure instanceof IllegalArgumentException ? failure.getMessage()
                    : failure instanceof SecurityException ? "Payment access denied. Review your assigned location."
                    : "Payment outcome is unconfirmed. Refresh and use Resolve / retry; do not create a replacement payment.";
            status.setText(notice); refresh();
        });
    }
}
