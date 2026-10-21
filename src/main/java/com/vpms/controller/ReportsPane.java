package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.VpmsBackend;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.function.Function;

public final class ReportsPane extends VBox {
    private final VpmsBackend backend;
    private final AuthenticatedUser actor;
    private final BackgroundTasks tasks;
    private final DatePicker from=new DatePicker(LocalDate.now(ReportFilter.ZONE).minusDays(29));
    private final DatePicker to=new DatePicker(LocalDate.now(ReportFilter.ZONE));
    private final CheckBox all=new CheckBox("All parking locations");
    private final Button generate=new Button("Generate report"),export=new Button("Export CSV");
    private final Label status=new Label("Choose dates and generate a report."),summary=new Label();
    private final TableView<ParkingReport.Day> days=new TableView<>();
    private final TableView<ParkingReport.Collection> collections=new TableView<>();
    private final TableView<ParkingReport.Current> current=new TableView<>();
    private ParkingLocation location;
    private ParkingReport report;
    private long version;
    private boolean loading;

    public ReportsPane(VpmsBackend backend,AuthenticatedUser actor,BackgroundTasks tasks) {
        super(12);this.backend=backend;this.actor=actor;this.tasks=tasks;
        if(actor.role()!=UserRole.ADMIN)throw new SecurityException("Admin access required.");
        setId("reports-pane");from.setId("report-from");to.setId("report-to");all.setId("report-all-locations");
        generate.setId("report-generate");export.setId("report-export");status.setId("report-status");summary.setId("report-summary");
        days.setId("report-days");collections.setId("report-collections");current.setId("report-current");
        status.setWrapText(true);summary.setWrapText(true);
        status.setMinHeight(Region.USE_PREF_SIZE);summary.setMinHeight(Region.USE_PREF_SIZE);
        column(days,"Day",value -> value.day().toString(),105);column(days,"Location",ParkingReport.Day::location,170);
        column(days,"Entries",value -> ""+value.entries(),75);column(days,"Exits",value -> ""+value.exits(),70);
        column(days,"Occupied at end*",value -> ""+value.occupiedAtEnd(),120);
        column(days,"Parking billed INR",value -> money(value.parkingBilled()),135);
        column(days,"Fines issued INR",value -> money(value.finesIssued()),125);
        column(days,"Receipts INR",value -> money(value.receipts()),115);column(days,"Waivers INR",value -> money(value.waivers()),110);
        column(collections,"Location",ParkingReport.Collection::location,200);column(collections,"Purpose",ParkingReport.Collection::purpose,135);
        column(collections,"Method",ParkingReport.Collection::method,105);column(collections,"Receipt count",value -> ""+value.count(),115);
        column(collections,"Collected INR",value -> money(value.amount()),160);
        column(current,"Location",ParkingReport.Current::location,185);column(current,"Total",value -> ""+value.total(),60);
        column(current,"Available",value -> ""+value.available(),80);column(current,"Occupied",value -> ""+value.occupied(),80);
        column(current,"Disabled empty",value -> ""+value.disabled(),115);column(current,"Overdue",value -> ""+value.overdue(),80);
        column(current,"Parking due INR",value -> money(value.parkingDue()),125);column(current,"Fine due INR",value -> money(value.fineDue()),115);
        column(current,"Pending waivers",value -> ""+value.pendingWaivers(),120);
        days.setPrefHeight(260);collections.setPrefHeight(170);current.setPrefHeight(140);
        days.setPlaceholder(new Label("Generate a report to view daily activity."));collections.setPlaceholder(new Label("No receipts in this period."));
        current.setPlaceholder(new Label("No report loaded."));
        generate.setOnAction(event -> refresh());export.setOnAction(event -> export());
        from.valueProperty().addListener((observable,old,value) -> invalidate());
        to.valueProperty().addListener((observable,old,value) -> invalidate());
        all.selectedProperty().addListener((observable,old,value) -> invalidate());
        getChildren().addAll(new Label("Admin reports • Dates use Indian Standard Time • Amounts are INR"),
                new FlowPane(12,8,new Label("From"),from,new Label("Through"),to,all),new HBox(12,generate,export),status,summary,
                new Label("Daily activity in the selected period"),days,
                note("* Occupied immediately before each day's end; today uses the report snapshot. Do not add daily occupancy counts together."),
                new Label("Collections in the selected period"),collections,
                new Label("Current occupancy and unpaid balances — all history at the snapshot"),current,
                note("Current balances do not use the date filter. Active visits without bills and estimated overstay fines are excluded. "
                        +"Pending waiver requests do not reduce debt. Charges, receipts and waivers can occur on different days."));
        controls();
    }
    private static Label note(String text) {var label=new Label(text);label.setWrapText(true);label.setMinHeight(Region.USE_PREF_SIZE);return label;}
    private static String money(BigDecimal value) {return value.setScale(2).toPlainString();}
    private static <T> void column(TableView<T> table,String title,Function<T,String> text,double width) {
        var column=new TableColumn<T,String>(title);column.setPrefWidth(width);
        column.setCellValueFactory(value -> new ReadOnlyStringWrapper(text.apply(value.getValue())));table.getColumns().add(column);
    }
    public void setLocation(ParkingLocation value) {location=value;invalidate();}
    private void invalidate() {
        ++version;loading=false;report=null;days.getItems().clear();collections.getItems().clear();current.getItems().clear();summary.setText("");
        status.setText("Choose dates and generate a report.");controls();
    }
    public void refresh() {
        if(loading || (location==null && !all.isSelected()))return;
        ReportFilter filter;
        try {filter=new ReportFilter(from.getValue(),to.getValue(),all.isSelected()?null:location.id());}
        catch(IllegalArgumentException failure){invalidate();status.setText(failure.getMessage());return;}
        long request=++version;loading=true;report=null;days.getItems().clear();collections.getItems().clear();current.getItems().clear();summary.setText("");controls();
        status.setText("Generating report…");
        tasks.submit(() -> backend.report(actor,filter),result -> {
            if(request!=version)return;
            loading=false;report=result;days.getItems().setAll(result.days());collections.getItems().setAll(result.collections());current.getItems().setAll(result.current());
            BigDecimal billed=BigDecimal.ZERO,fines=BigDecimal.ZERO,receipts=BigDecimal.ZERO,waivers=BigDecimal.ZERO;long entries=0,exits=0;
            for(var day:result.days()) {entries+=day.entries();exits+=day.exits();billed=billed.add(day.parkingBilled());fines=fines.add(day.finesIssued());receipts=receipts.add(day.receipts());waivers=waivers.add(day.waivers());}
            summary.setText("Period totals • Entries: "+entries+" • Exits: "+exits+" • Parking billed: INR "+money(billed)
                    +" • Fines issued: INR "+money(fines)+" • Collected: INR "+money(receipts)+" • Waivers approved: INR "+money(waivers));
            status.setText("Report ready. Snapshot: "+DateTimeFormatter.ofPattern("dd MMM uuuu HH:mm:ss 'IST'").withZone(ReportFilter.ZONE).format(result.observedAt()));controls();
        },failure -> {
            if(request!=version)return;
            loading=false;status.setText(failure instanceof IllegalArgumentException ? failure.getMessage() : failure instanceof SecurityException
                    ? "Admin access changed. Sign in again." : "Could not generate report. Check the connection and try again.");controls();
        });
    }
    private void export() {
        if(report==null || loading)return;
        var snapshot=report;long request=version;
        var chooser=new FileChooser();chooser.setTitle("Save VPMS report");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV report","*.csv"));
        chooser.setInitialFileName("VPMS-report-"+snapshot.filter().from()+"-to-"+snapshot.filter().to()+".csv");
        var file=chooser.showSaveDialog(getScene().getWindow());if(file==null)return;
        tasks.submit(() -> {Files.writeString(file.toPath(),ReportCsv.format(snapshot),StandardCharsets.UTF_8);return true;},
                saved -> {if(request==version)status.setText("CSV report saved to "+file.getName()+".");},
                failure -> {if(request==version)status.setText("Could not save CSV. Choose a writable location and try again.");});
    }
    private void controls() {generate.setDisable(loading || (location==null && !all.isSelected()));export.setDisable(loading || report==null);}
}
