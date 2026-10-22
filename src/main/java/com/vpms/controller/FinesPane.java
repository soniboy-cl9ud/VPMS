package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.*;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Function;

public final class FinesPane extends VBox {
    private final VpmsBackend backend;
    private final AuthenticatedUser actor;
    private final BackgroundTasks tasks;
    private final BooleanProperty writing;
    private final Runnable changed;
    private final ComboBox<FineVisit> visits=new ComboBox<>();
    private final TableView<FineRecord> fines=new TableView<>();
    private final TableView<WaiverRecord> waivers=new TableView<>();
    private final Label fineDetails=new Label("Select a fine to review its balance.");
    private final Label visitDetails=new Label();
    private final TextArea waiverDetails=new TextArea();
    private final TextField fineAmount=new TextField(),requestAmount=new TextField(),approvalAmount=new TextField();
    private final TextArea fineReason=new TextArea(),requestReason=new TextArea(),decisionReason=new TextArea();
    private final Button issue=new Button("Issue fine"),requestWaiver=new Button("Request waiver"),approve=new Button("Approve amount"),reject=new Button("Reject request");
    private final Button refresh=new Button("Refresh fines and requests");
    private final Button reviewed=new Button("Review complete — start a new fine");
    private final Label status=new Label("Select a parking location.");
    private final TabPane sections=Ui.tabs();
    private ParkingLocation location;
    private FineWorkspace workspace;
    private long version,preferredFine=-1,preferredWaiver=-1;
    private boolean loading,unconfirmedIssue;
    private String notice="";
    private String uncertainFineHint="";

    public FinesPane(VpmsBackend backend,AuthenticatedUser actor,BackgroundTasks tasks,BooleanProperty writing,Runnable changed) {
        super(10);this.backend=backend;this.actor=actor;this.tasks=tasks;this.writing=writing;this.changed=changed;
        setId("fines-pane");status.setId("fine-status");status.setWrapText(true);refresh.setId("fines-refresh");
        fineDetails.setId("fine-details");fineDetails.setWrapText(true);fineDetails.setMinHeight(Region.USE_PREF_SIZE);
        visits.setId("fine-visit");visits.setMaxWidth(Double.MAX_VALUE);
        field(fineAmount,"fine-amount","Fine amount INR");field(requestAmount,"waiver-request-amount","Requested reduction INR");field(approvalAmount,"waiver-approval-amount","Approved reduction INR");
        area(fineReason,"fine-reason");area(requestReason,"waiver-request-reason");area(decisionReason,"waiver-decision-reason");
        issue.setId("fine-issue");requestWaiver.setId("waiver-request");approve.setId("waiver-approve");reject.setId("waiver-reject");
        fines.setId("fines-table");Ui.fitRows(fines,3,6);
        column(fines,"Fine #",value -> Long.toString(value.id()));column(fines,"Vehicle",FineRecord::plate);
        column(fines,"Kind",FineRecord::kind);column(fines,"Original INR",value -> BillText.money(value.amount()));
        column(fines,"Paid INR",value -> BillText.money(value.paid()));
        column(fines,"Waived INR",value -> BillText.money(value.waived()));column(fines,"Due INR",value -> BillText.money(value.outstanding()));
        fines.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);fines.setPlaceholder(new Label("No fines at this location."));
        fines.getSelectionModel().selectedItemProperty().addListener((observable,old,selected) -> {
            fineDetails.setText(selected==null ? "Select a fine to review its balance." : FineText.fine(selected));
            if(!loading && selected!=null) preferredFine=selected.id();
            requestAmount.setText(selected==null ? "" : selected.outstanding().toPlainString());requestReason.clear();controls();
        });
        visitDetails.setId("fine-visit-details");visitDetails.setWrapText(true);visitDetails.setMinHeight(Region.USE_PREF_SIZE);
        visits.valueProperty().addListener((observable,old,selected) -> {
            visitDetails.setText(selected==null ? "" : "Entry: "+BillText.time(selected.enteredAt())+"\nExit: "+(selected.exitedAt()==null ? "Still parked" : BillText.time(selected.exitedAt())));controls();
        });
        VBox issueForm=new VBox(7,new Label("Issue a manual fine"),new Label("Parking visit"),visits,visitDetails,new Label("Amount INR"),fineAmount,new Label("Reason"),fineReason,issue);
        VBox requestForm=new VBox(7,new Label("Request a fine reduction"),new Label("Select a fine in the table above."),new Label("Amount INR"),requestAmount,new Label("Reason"),requestReason,requestWaiver);
        issueForm.getStyleClass().add("card");requestForm.getStyleClass().add("card");
        HBox forms=new HBox(12,issueForm);
        if(actor.role()==UserRole.EMPLOYEE) forms.getChildren().add(requestForm);
        HBox.setHgrow(issueForm,Priority.ALWAYS);HBox.setHgrow(requestForm,Priority.ALWAYS);issueForm.setPrefWidth(420);requestForm.setPrefWidth(420);
        reviewed.setId("fine-review-complete");reviewed.setVisible(false);reviewed.setManaged(false);
        reviewed.setOnAction(event -> {unconfirmedIssue=false;notice="Review completed. A new submission creates a separate fine.";status.setText(notice);controls();});
        TitledPane fineInfo=new TitledPane("Selected fine details",fineDetails);fineInfo.setId("fine-info-toggle");fineInfo.setExpanded(false);
        Tab fineTab=new Tab("Fines",new VBox(8,fines,fineInfo,forms,reviewed));
        waivers.setId("waivers-table");Ui.fitRows(waivers,3,6);
        column(waivers,"Request #",value -> Long.toString(value.id()));column(waivers,"Fine #",value -> Long.toString(value.fineId()));
        column(waivers,"Vehicle",WaiverRecord::plate);column(waivers,"Requested INR",value -> BillText.money(value.requestedAmount()));
        column(waivers,"Status",WaiverRecord::status);column(waivers,"Approved INR",value -> BillText.money(value.approvedAmount()));
        waivers.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);waivers.setPlaceholder(new Label("No waiver requests at this location."));
        waiverDetails.setId("waiver-details");waiverDetails.setEditable(false);waiverDetails.setWrapText(true);waiverDetails.setPrefRowCount(5);
        waivers.getSelectionModel().selectedItemProperty().addListener((observable,old,selected) -> {
            waiverDetails.setText(selected==null ? "" : FineText.waiver(selected));
            approvalAmount.setText(selected==null ? "" : selected.requestedAmount().min(selected.fineOutstanding()).toPlainString());decisionReason.clear();
            if(!loading && selected!=null) preferredWaiver=selected.id();controls();
        });
        VBox review=new VBox(8,new Label("Approval may be full or partial; rejection approves zero."),new Label("Approved amount INR"),approvalAmount,
                new Label("Decision reason"),decisionReason,new HBox(10,approve,reject));
        Tab requestTab=new Tab("Waiver requests",new VBox(10,waivers,waiverDetails,
                actor.role()==UserRole.ADMIN ? review : new Label("An Admin must decide your request. Refresh to check its status.")));
        sections.setId("fine-sections");sections.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);sections.getTabs().addAll(fineTab,requestTab);
        refresh.setOnAction(event -> refresh());writing.addListener((observable,old,value) -> controls());
        issue.setOnAction(event -> {
            if(issue.isDisabled()) return;
            try {var visit=visits.getValue();var amount=new BigDecimal(fineAmount.getText().trim());String reason=fineReason.getText();long locationId=location.id();
                uncertainFineHint="Location #"+locationId+", visit #"+visit.sessionId()+", "+visit.plate()+", INR "+amount.toPlainString()+", reason: "+reason;
                mutate("fine",() -> backend.issueFine(actor,locationId,visit.sessionId(),amount,reason),result -> {
                    preferredFine=result.id();fineAmount.clear();fineReason.clear();unconfirmedIssue=false;
                });
            } catch(NumberFormatException invalid) {status.setText("Enter a valid fine amount, for example 100.00.");}
        });
        requestWaiver.setOnAction(event -> {
            if(requestWaiver.isDisabled()) return;
            try {var fine=fines.getSelectionModel().getSelectedItem();var amount=new BigDecimal(requestAmount.getText().trim());String reason=requestReason.getText();long locationId=location.id();
                mutate("waiver request",() -> backend.requestWaiver(actor,locationId,fine.id(),amount,reason),result -> {
                    preferredWaiver=result.id();sections.getSelectionModel().select(requestTab);requestReason.clear();
                });
            } catch(NumberFormatException invalid) {status.setText("Enter a valid requested amount.");}
        });
        approve.setOnAction(event -> decide(true));reject.setOnAction(event -> decide(false));
        Label help=new Label("Review fines or handle waiver requests for this location.");help.setWrapText(true);help.getStyleClass().add("muted");
        getChildren().addAll(help,refresh,status,sections);controls();
    }
    private static void field(TextField field,String id,String prompt) {field.setId(id);field.setPromptText(prompt);}
    private static void area(TextArea area,String id) {area.setId(id);area.setWrapText(true);area.setPrefRowCount(2);}
    private static <T> void column(TableView<T> table,String title,Function<T,String> value) {
        TableColumn<T,String> column=new TableColumn<>(title);column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));table.getColumns().add(column);
    }
    private void controls() {
        boolean unavailable=writing.get() || loading || location==null || workspace==null || workspace.currentRole()!=actor.role();
        visits.setDisable(unavailable);fineAmount.setDisable(unavailable);fineReason.setDisable(unavailable);
        issue.setDisable(unavailable || visits.getValue()==null || unconfirmedIssue);
        refresh.setDisable(writing.get() || loading || location==null);fines.setDisable(writing.get() || loading);waivers.setDisable(writing.get() || loading);
        FineRecord fine=fines.getSelectionModel().getSelectedItem();
        boolean pending=fine!=null && workspace!=null && workspace.waivers().stream().anyMatch(value -> value.fineId()==fine.id() && value.status().equals("PENDING"));
        boolean canRequest=!unavailable && actor.role()==UserRole.EMPLOYEE && fine!=null && fine.outstanding().signum()>0 && !pending;
        requestWaiver.setDisable(!canRequest);requestAmount.setDisable(!canRequest);requestReason.setDisable(!canRequest);
        WaiverRecord waiver=waivers.getSelectionModel().getSelectedItem();
        boolean canDecide=!unavailable && actor.role()==UserRole.ADMIN && waiver!=null && waiver.status().equals("PENDING") && waiver.requestedById()!=actor.id();
        approvalAmount.setDisable(!canDecide);decisionReason.setDisable(!canDecide);
        approve.setDisable(!canDecide || waiver.fineOutstanding().signum()<=0);reject.setDisable(!canDecide);
        reviewed.setVisible(unconfirmedIssue);reviewed.setManaged(unconfirmedIssue);reviewed.setDisable(unavailable);
    }
    public void setLocation(ParkingLocation location) {
        this.location=location;version++;workspace=null;loading=false;preferredFine=-1;preferredWaiver=-1;notice="";
        visits.getItems().clear();fines.getItems().clear();waivers.getItems().clear();waiverDetails.clear();fineAmount.clear();fineReason.clear();
        status.setText(location==null ? "Select a location." : "Open Fines & waivers to load records.");controls();
    }
    public void refresh() {
        if(location==null || writing.get()) return;
        long token=++version;long locationId=location.id();loading=true;controls();status.setText(notice.isEmpty() ? "Loading fines and requests…" : notice+" Loading balances…");
        long visitId=visits.getValue()==null ? -1 : visits.getValue().sessionId();
        tasks.submit(() -> backend.fines(actor,locationId),loaded -> {
            if(token!=version) return;
            workspace=loaded;visits.getItems().setAll(loaded.visits());
            visits.setValue(loaded.visits().stream().filter(value -> value.sessionId()==visitId).findFirst().orElse(loaded.visits().isEmpty() ? null : loaded.visits().getFirst()));
            fines.getItems().setAll(loaded.fines());
            if(!loaded.fines().isEmpty()) fines.getSelectionModel().select(loaded.fines().stream().filter(value -> value.id()==preferredFine).findFirst().orElse(loaded.fines().getFirst()));
            waivers.getItems().setAll(loaded.waivers());
            if(!loaded.waivers().isEmpty()) waivers.getSelectionModel().select(loaded.waivers().stream().filter(value -> value.id()==preferredWaiver).findFirst()
                    .orElse(loaded.waivers().stream().filter(value -> value.status().equals("PENDING")).findFirst().orElse(loaded.waivers().getFirst())));
            loading=false;
            status.setText(loaded.currentRole()!=actor.role() ? "Your account role changed. Sign in again before continuing."
                    : (notice.isEmpty() ? "" : notice+" ")+loaded.fines().size()+" fines • "+loaded.waivers().stream().filter(value -> value.status().equals("PENDING")).count()+" pending requests."
                    +(unconfirmedIssue ? " Review the unconfirmed fine: "+uncertainFineHint : ""));controls();
        },failure -> {
            if(token!=version) return;
            loading=false;workspace=null;visits.getItems().clear();fines.getItems().clear();waivers.getItems().clear();waiverDetails.clear();
            status.setText((notice.isEmpty() ? "" : notice+" ")+"Could not load fines. Check the connection and your current location access.");controls();
        });
    }
    private void decide(boolean approval) {
        if(approval ? approve.isDisabled() : reject.isDisabled()) return;
        try {var waiver=waivers.getSelectionModel().getSelectedItem();long locationId=location.id();String reason=decisionReason.getText();
            var amount=approval ? new BigDecimal(approvalAmount.getText().trim()) : BigDecimal.ZERO;
            mutate("waiver decision",() -> backend.decideWaiver(actor,locationId,waiver.id(),approval,amount,reason),result -> preferredWaiver=result.id());
        } catch(NumberFormatException invalid) {status.setText("Enter a valid approved amount.");}
    }
    private void mutate(String action,Callable<FineActionResult> work,java.util.function.Consumer<FineActionResult> completed) {
        writing.set(true);status.setText("Saving "+action+"…");
        tasks.submit(work,result -> {
            writing.set(false);completed.accept(result);notice=(result.recovered() ? "Existing " : "Saved ")+action+" #"+result.id()+".";
            changed.run();refresh();
        },failure -> {
            writing.set(false);
            if(failure instanceof FineException || failure instanceof IllegalArgumentException || failure instanceof SecurityException) notice=failure.getMessage();
            else {
                notice="The "+action+" outcome is unconfirmed. Refresh and review the saved records before another submission.";
                if(action.equals("fine")) unconfirmedIssue=true;
            }
            refresh();
        });
    }
}
