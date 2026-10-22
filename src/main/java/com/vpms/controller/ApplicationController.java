package com.vpms.controller;

import com.vpms.model.*;
import com.vpms.service.AuthenticationException;
import com.vpms.service.CheckInException;
import com.vpms.service.SchemaUpdateRequiredException;
import com.vpms.service.VpmsBackend;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Actor identity stays in memory; forms never supply roles or actor IDs. */
public final class ApplicationController implements AutoCloseable {
    private final Stage stage;
    private final VpmsBackend backend;
    private final ExecutorService workers = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "vpms-background");
        thread.setDaemon(true);
        return thread;
    });
    private AuthenticatedUser signedIn;
    private long screenVersion;
    private long slotRequest;
    private boolean closed;

    public ApplicationController(Stage stage, VpmsBackend backend) {
        this.stage = stage;
        this.backend = backend;
        stage.setMinWidth(940);
        stage.setMinHeight(680);
    }

    public void showLogin() {
        signedIn = null;
        screenVersion++;
        slotRequest++;
        stage.setTitle("VPMS | Sign in");
        Label status = label("Enter your application username and password.", "login-status");
        TextField username = new TextField();
        username.setId("login-username");
        username.setPromptText("Your username");
        PasswordField password = new PasswordField();
        password.setId("login-password");
        password.setPromptText("Application password");
        Button login = button("Sign in", "login-submit");
        login.setDefaultButton(true);
        Button setup = button("Set up application passwords", "open-password-setup");
        Button check = button("Check database connection", "database-check");
        login.setOnAction(event -> {
            String name = username.getText();
            char[] secret = password.getText().toCharArray();
            password.clear();
            login.setDisable(true);
            setup.setDisable(true);
            check.setDisable(true);
            status.setText("Signing in…");
            run(() -> {
                try { return backend.login(name, secret); }
                finally { java.util.Arrays.fill(secret, '\0'); }
            }, user -> {
                signedIn = user;
                showDashboard();
            }, failure -> {
                status.setText(failure instanceof SchemaUpdateRequiredException ? failure.getMessage()
                        : failure instanceof AuthenticationException
                        ? "Invalid username or password. Accounts without a configured password cannot sign in."
                        : "Sign-in could not reach the database. Check private settings and MySQL permissions.");
                login.setDisable(false);
                setup.setDisable(false);
                check.setDisable(false);
                password.requestFocus();
            });
        });
        setup.setOnAction(event -> showPasswordSetup());
        check.setOnAction(event -> {
            check.setDisable(true);
            status.setText("Checking database…");
            run(backend::checkDatabase, available -> {
                status.setText(available ? "Connected. VPMS is ready (schema 1.2.0)."
                        : "Database update required. Follow docs/SLOTS.md to install schema 1.2.0.");
                check.setDisable(false);
            }, failure -> {
                status.setText("Connection check failed. Review private configuration and database permissions.");
                check.setDisable(false);
            });
        });
        VBox tools=new VBox(8,Ui.note("Manage application passwords or check the database connection."),setup,check);
        TitledPane setupTools=new TitledPane("Setup & connection",tools);setupTools.setId("login-tools");setupTools.setExpanded(false);
        login.setMaxWidth(Double.MAX_VALUE);
        VBox form = Ui.card(heading("VPMS"), Ui.note("Vehicle Parking Management System"),
                label("Username", null), username, label("Password", null), password, login, status,setupTools);
        form.setId("login-card");form.setMaxWidth(420);
        setScreen(form);
    }

    private void showPasswordSetup() {
        signedIn = null;
        screenVersion++;
        stage.setTitle("VPMS | Password setup");
        TextField owner = new TextField("root");
        owner.setId("setup-owner");
        PasswordField ownerPassword = new PasswordField();
        ownerPassword.setId("setup-owner-password");
        ownerPassword.setPromptText("MySQL administrator password");
        ComboBox<String> account = new ComboBox<>();
        account.setId("setup-account");
        account.getItems().setAll("admin", "campus.staff", "market.staff");
        account.setEditable(true);
        account.setValue("admin");
        account.getEditor().setText("admin");
        PasswordField newPassword = new PasswordField();
        newPassword.setId("setup-new-password");
        PasswordField confirmation = new PasswordField();
        confirmation.setId("setup-confirm-password");
        Label status = label("Use at least 12 characters, up to 72 UTF-8 bytes. Passwords are case-sensitive.", "setup-status");
        Button save = button("Set application password", "setup-save");
        Button back = button("Back to sign in", "setup-back");
        save.setOnAction(event -> {
            String ownerName = owner.getText();
            String appName = account.getEditor().getText();
            char[] ownerSecret = ownerPassword.getText().toCharArray();
            char[] newSecret = newPassword.getText().toCharArray();
            char[] confirmSecret = confirmation.getText().toCharArray();
            ownerPassword.clear();
            newPassword.clear();
            confirmation.clear();
            save.setDisable(true);
            back.setDisable(true);
            status.setText("Setting application password…");
            run(() -> {
                try {
                    backend.setPassword(ownerName, ownerSecret, appName, newSecret, confirmSecret);
                    return true;
                } finally {
                    java.util.Arrays.fill(ownerSecret, '\0');
                    java.util.Arrays.fill(newSecret, '\0');
                    java.util.Arrays.fill(confirmSecret, '\0');
                }
            }, success -> {
                status.setText("Password saved. Return to sign in, or configure another application account.");
                save.setDisable(false);
                back.setDisable(false);
            }, failure -> {
                status.setText(failure instanceof IllegalArgumentException ? failure.getMessage()
                        : "Password setup failed. Check the MySQL administrator credentials and UPDATE permission.");
                save.setDisable(false);
                back.setDisable(false);
            });
        });
        back.setOnAction(event -> showLogin());
        VBox form = new VBox(10, heading("Application password setup"),
                label("Local administrator setup changes only an existing active user's password. "
                        + "The MySQL administrator credentials are used for this operation and are not saved.", null),
                label("MySQL administrator username", null), owner,
                label("MySQL administrator password", null), ownerPassword,
                new Separator(), label("VPMS application username", null), account,
                label("New application password", null), newPassword,
                label("Confirm application password", null), confirmation, status, save, back);
        form.setMaxWidth(640);
        setScreen(form);
    }

    private void showDashboard() {
        screenVersion++;
        AuthenticatedUser actor = signedIn;
        stage.setTitle("VPMS | Dashboard");
        ComboBox<ParkingLocation> locations = new ComboBox<>();
        locations.setId("dashboard-locations");
        locations.setMaxWidth(Double.MAX_VALUE);
        Label address = label("", "dashboard-address");
        Label counts = label("Select a location to view slots.", "dashboard-counts");
        Label status = label("Loading permitted locations…", "dashboard-status");
        TableView<ParkingSlot> table = new TableView<>();
        table.setId("dashboard-slots");
        table.setPlaceholder(new Label("No slots match the current view."));
        var slotData=FXCollections.<ParkingSlot>observableArrayList();
        var visibleSlots=new FilteredList<>(slotData);
        table.setItems(visibleSlots);
        ComboBox<String> categoryFilter=new ComboBox<>();categoryFilter.setId("slot-category-filter");
        categoryFilter.getItems().add("All categories");
        for(var category:VehicleCategory.values()) categoryFilter.getItems().add(category.getDisplayName());
        categoryFilter.getSelectionModel().selectFirst();categoryFilter.setPrefWidth(195);
        ComboBox<String> statusFilter=new ComboBox<>();statusFilter.setId("slot-status-filter");
        statusFilter.getItems().setAll("All statuses","Available","Occupied","Disabled","Overdue");
        statusFilter.getSelectionModel().selectFirst();statusFilter.setPrefWidth(150);
        TextField slotSearch=new TextField();slotSearch.setId("slot-search");slotSearch.setPromptText("Find a slot, e.g. C-05");slotSearch.setPrefWidth(220);
        Runnable filterSlots=() -> {
            table.getSelectionModel().clearSelection();
            String text=slotSearch.getText().trim().toUpperCase(java.util.Locale.ROOT);
            String category=categoryFilter.getValue(),state=statusFilter.getValue();
            visibleSlots.setPredicate(slot -> (category==null || category.equals("All categories") || slot.category().getDisplayName().equals(category))
                    && (state==null || state.equals("All statuses") || state.equals("Overdue") && slot.overdue()
                    || slot.availability().name().equalsIgnoreCase(state)) && slot.code().toUpperCase(java.util.Locale.ROOT).contains(text));
        };
        categoryFilter.valueProperty().addListener((observable,old,value) -> filterSlots.run());
        statusFilter.valueProperty().addListener((observable,old,value) -> filterSlots.run());
        slotSearch.textProperty().addListener((observable,old,value) -> filterSlots.run());
        TableColumn<ParkingSlot, String> slotColumn = new TableColumn<>("Slot");
        slotColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().code()));
        TableColumn<ParkingSlot, String> categoryColumn = new TableColumn<>("Vehicle category");
        categoryColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().category().getDisplayName()));
        TableColumn<ParkingSlot, String> availabilityColumn = new TableColumn<>("Status");
        availabilityColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().availability().name()
                + (cell.getValue().overdue() ? " • OVERDUE" : "")));
        availabilityColumn.setCellFactory(column -> new TableCell<>() {
            @Override protected void updateItem(String item,boolean empty) {
                super.updateItem(item,empty);setText(null);setGraphic(null);
                if(empty || item==null) return;
                boolean overdue=item.contains("OVERDUE");
                String state=overdue ? "overdue" : item.toLowerCase(java.util.Locale.ROOT);
                Label badge=new Label(overdue ? "Overdue" : state.substring(0,1).toUpperCase(java.util.Locale.ROOT)+state.substring(1));
                badge.getStyleClass().addAll("status-pill","status-"+state);setGraphic(badge);
            }
        });
        table.getColumns().add(slotColumn);
        table.getColumns().add(categoryColumn);
        table.getColumns().add(availabilityColumn);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setFixedCellSize(30);
        Button refresh = button("Refresh", "dashboard-refresh");
        Button logout = button("Log out", "dashboard-logout");
        logout.setOnAction(event -> showLogin());
        var writing = new SimpleBooleanProperty(false);
        BackgroundTasks background = new BackgroundTasks() {
            @Override
            public <T> void submit(Callable<T> work, Consumer<T> success, Consumer<Throwable> failure) {
                ApplicationController.this.run(work, success, failure);
            }
        };
        TabPane dashboardTabs = Ui.tabs();
        dashboardTabs.setId("dashboard-tabs");
        dashboardTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        Tab slotsTab = new Tab("Parking slots");
        BillsPane billsPane = new BillsPane(backend, actor, background);
        Tab billsTab = new Tab("Parking bills", billsPane);
        PaymentsPane paymentsPane=new PaymentsPane(backend,actor,background,writing,billsPane::refresh);
        Tab paymentsTab=new Tab("Payments",paymentsPane);
        dashboardTabs.getTabs().addAll(slotsTab, billsTab, paymentsTab);
        if (actor.role()==UserRole.ADMIN) dashboardTabs.getTabs().add(new Tab("Vehicle history",new VehicleHistoryPane(backend,actor,background)));
        FinesPane finesPane=new FinesPane(backend,actor,background,writing,billsPane::refresh);
        Tab finesTab=new Tab("Fines & waivers",finesPane);dashboardTabs.getTabs().add(finesTab);
        billsPane.onCollectPayment(bill -> {
            paymentsPane.selectBill(bill);
            if (dashboardTabs.getSelectionModel().getSelectedItem()==paymentsTab) paymentsPane.refresh();
            else dashboardTabs.getSelectionModel().select(paymentsTab);
        });
        dashboardTabs.getSelectionModel().selectedItemProperty().addListener((observable, old, selected) -> {
            if (selected == billsTab) billsPane.refresh();
            if (selected == paymentsTab) paymentsPane.refresh();
            if (selected == finesTab) finesPane.refresh();
        });
        TabPane workflowTabs = Ui.tabs();
        workflowTabs.setId("slot-workflows");
        workflowTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        Tab assignTab = new Tab("Assign");
        Tab checkoutTab = new Tab("Checkout");
        workflowTabs.getTabs().addAll(assignTab, checkoutTab);
        writing.addListener((observable, old, busy) -> {
            locations.setDisable(busy);
            table.setDisable(busy);
            refresh.setDisable(busy);
            logout.setDisable(busy);
            dashboardTabs.setDisable(busy);
            workflowTabs.setDisable(busy);
            categoryFilter.setDisable(busy);statusFilter.setDisable(busy);slotSearch.setDisable(busy);
        });
        Label selectedSlot = label("Select an AVAILABLE slot in the table.", "checkin-selected-slot");
        TextField registration = new TextField();
        registration.setId("checkin-registration");
        registration.setPromptText("Vehicle registration, e.g. MH 12 AB 1234");
        Button assign = button("Assign slot", "checkin-assign");
        Label assignmentStatus = label("", "checkin-status");
        Runnable updateAssignmentControls = () -> {
            ParkingSlot selected = table.getSelectionModel().getSelectedItem();
            boolean available = selected != null && selected.availability() == ParkingSlot.Availability.AVAILABLE;
            boolean canAssign = available && !writing.get();
            registration.setDisable(!canAssign);
            assign.setDisable(!canAssign);
            selectedSlot.setText(selected == null ? "Select an AVAILABLE slot in the table."
                    : "Selected: " + selected.code() + " • " + selected.category().getDisplayName()
                    + (available ? "" : " • " + selected.availability() + " — choose an available slot"));
        };
        table.getSelectionModel().selectedItemProperty().addListener((observable, old, value) -> {
            registration.clear();
            updateAssignmentControls.run();
        });
        writing.addListener((observable, old, value) -> updateAssignmentControls.run());
        updateAssignmentControls.run();
        Consumer<Throwable> readFailure = failure -> {
            slotData.clear();
            counts.setText("Slot data unavailable.");
            status.setText(failure instanceof SecurityException
                    ? "Access is no longer available. Log out and sign in again."
                    : "Could not load parking data. Check the database connection and try Refresh.");
        };
        Consumer<ParkingLocation> loadSlots = location -> {
            long request = ++slotRequest;
            slotData.clear();
            counts.setText("Loading slots…");
            if (location == null) {
                address.setText("");
                counts.setText("No location selected.");
                return;
            }
            address.setText(location.address() + (location.active() ? "" : " • Location inactive"));
            status.setText("Loading current availability…");
            run(() -> backend.slots(actor, location.id()), slots -> {
                if (request != slotRequest) return;
                slotData.setAll(slots);
                counts.setText("Total: " + slots.size() + "   Available: "
                        + count(slots, ParkingSlot.Availability.AVAILABLE) + "   Occupied: "
                        + count(slots, ParkingSlot.Availability.OCCUPIED) + "   Disabled: "
                        + count(slots, ParkingSlot.Availability.DISABLED)
                        + "   Overdue: " + slots.stream().filter(ParkingSlot::overdue).count());
                status.setText("Current database availability. Refresh to reload.");
            }, failure -> { if (request == slotRequest) readFailure.accept(failure); });
        };
        SlotManagementPane slotAdmin=actor.role()==UserRole.ADMIN
                ? new SlotManagementPane(backend,actor,background,writing,() -> loadSlots.accept(locations.getValue())) : null;
        Tab slotAdminTab=slotAdmin==null ? null : new Tab("Slot management",slotAdmin);
        if(slotAdminTab!=null) {
            dashboardTabs.getTabs().add(slotAdminTab);
            dashboardTabs.getSelectionModel().selectedItemProperty().addListener((observable,old,selected) -> {
                if(selected==slotAdminTab) slotAdmin.refresh();
            });
        }
        ReportsPane reports=actor.role()==UserRole.ADMIN ? new ReportsPane(backend,actor,background) : null;
        Tab reportsTab=reports==null ? null : new Tab("Reports",reports);
        if(reportsTab!=null) {
            dashboardTabs.getTabs().add(reportsTab);
            dashboardTabs.getSelectionModel().selectedItemProperty().addListener((observable,old,selected) -> {
                if(selected==reportsTab) reports.refresh();
            });
        }
        CheckoutPane checkoutPane = new CheckoutPane(backend, actor, background, writing, (location, result) -> {
            loadSlots.accept(location);
            billsPane.showReceipt(location, result);
            if (dashboardTabs.getSelectionModel().getSelectedItem() == billsTab) billsPane.refresh();
            else dashboardTabs.getSelectionModel().select(billsTab);
        }, () -> loadSlots.accept(locations.getValue()));
        checkoutTab.setContent(checkoutPane);
        table.getSelectionModel().selectedItemProperty().addListener((observable, old, selected) -> {
            checkoutPane.select(locations.getValue(), selected);
            if (selected != null) workflowTabs.getSelectionModel().select(
                    selected.availability() == ParkingSlot.Availability.OCCUPIED ? checkoutTab : assignTab);
        });
        Runnable finishAssignment = () -> writing.set(false);
        assign.setOnAction(event -> {
            ParkingLocation location = locations.getValue();
            ParkingSlot selected = table.getSelectionModel().getSelectedItem();
            if (writing.get() || location == null || selected == null
                    || selected.availability() != ParkingSlot.Availability.AVAILABLE) return;
            String plate = registration.getText();
            writing.set(true);
            locations.setDisable(true);
            table.setDisable(true);
            refresh.setDisable(true);
            logout.setDisable(true);
            assignmentStatus.setText("Assigning vehicle to " + selected.code() + "…");
            assignmentStatus.getStyleClass().remove("error");
            run(() -> backend.checkIn(actor, location.id(), selected.id(), plate), receipt -> {
                finishAssignment.run();
                registration.clear();
                assignmentStatus.setText("Assigned " + receipt.registrationNumber() + " to " + receipt.slotCode()
                        + ". Session #" + receipt.sessionId() + "."
                        + (receipt.outstandingFines().signum() > 0
                        ? " Outstanding fines across locations: INR " + receipt.outstandingFines().toPlainString()
                                + ". Please inform the driver." : ""));
                loadSlots.accept(location);
            }, failure -> {
                finishAssignment.run();
                assignmentStatus.getStyleClass().add("error");
                assignmentStatus.setText(failure instanceof CheckInException || failure instanceof IllegalArgumentException
                        ? failure.getMessage() : failure instanceof SecurityException
                        ? "You no longer have access to this location. Log out and sign in again."
                        : "Assignment could not be confirmed. Refresh and check the vehicle/slot before retrying; "
                                + "the database may have completed the assignment.");
                if (!(failure instanceof IllegalArgumentException)) loadSlots.accept(location);
            });
        });
        Runnable loadLocations = () -> {
            long selected = locations.getValue() == null ? -1 : locations.getValue().id();
            ++slotRequest;
            locations.setDisable(true);
            refresh.setDisable(true);
            slotData.clear();
            counts.setText("Loading permitted locations…");
            run(() -> backend.locations(actor), permitted -> {
                locations.setValue(null);
                locations.getItems().setAll(permitted);
                locations.setDisable(false);
                refresh.setDisable(false);
                if (permitted.isEmpty()) {
                    counts.setText("No locations assigned.");
                    status.setText("Ask your administrator to assign a parking location.");
                } else {
                    locations.setValue(permitted.stream().filter(value -> value.id() == selected)
                            .findFirst().orElse(permitted.getFirst()));
                }
            }, failure -> {
                locations.getItems().clear();
                locations.setValue(null);
                refresh.setDisable(false);
                readFailure.accept(failure);
            });
        };
        locations.valueProperty().addListener((observable, old, value) -> {
            assignmentStatus.setText("");
            checkoutPane.clearStatus();
            checkoutPane.select(value, null);
            billsPane.setLocation(value);
            paymentsPane.setLocation(value);
            finesPane.setLocation(value);
            if(reports!=null) {
                reports.setLocation(value);
                if(dashboardTabs.getSelectionModel().getSelectedItem()==reportsTab) reports.refresh();
            }
            if(slotAdmin!=null) {
                slotAdmin.setLocation(value);
                if(dashboardTabs.getSelectionModel().getSelectedItem()==slotAdminTab) slotAdmin.refresh();
            }
            if (dashboardTabs.getSelectionModel().getSelectedItem() == billsTab) billsPane.refresh();
            if (dashboardTabs.getSelectionModel().getSelectedItem() == paymentsTab) paymentsPane.refresh();
            if (dashboardTabs.getSelectionModel().getSelectedItem() == finesTab) finesPane.refresh();
            loadSlots.accept(value);
        });
        refresh.setOnAction(event -> loadLocations.run());
        VBox assignmentPanel = new VBox(10, Ui.title("Assign vehicle"),
                selectedSlot, registration, assign, assignmentStatus);
        assignTab.setContent(assignmentPanel);
        workflowTabs.setPrefWidth(330);
        workflowTabs.setMinWidth(300);
        HBox parkingArea = new HBox(14, table, workflowTabs);
        HBox.setHgrow(table, Priority.ALWAYS);
        table.setPrefWidth(560);
        table.setMinWidth(420);
        table.prefHeightProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(() -> Math.max(230,Math.min(620,Math.min(stage.getHeight()-375,50+Math.max(6,visibleSlots.size())*30))),stage.heightProperty(),visibleSlots));
        table.setMinHeight(230);table.setMaxHeight(Region.USE_PREF_SIZE);
        slotsTab.setContent(new VBox(10,new FlowPane(10,8,slotSearch,categoryFilter,statusFilter),parkingArea,status));
        VBox identity=new VBox(2,heading("Parking dashboard"),label(actor.displayName()+" • "+actor.role(),"dashboard-user"));
        Region headerSpace=new Region();HBox.setHgrow(headerSpace,Priority.ALWAYS);
        HBox header=new HBox(10,identity,headerSpace,refresh,logout);header.setAlignment(Pos.CENTER_LEFT);
        locations.setPrefWidth(350);locations.setMaxWidth(450);
        address.getStyleClass().add("muted");address.setMinHeight(Region.USE_PREF_SIZE);
        HBox locationBar=new HBox(12,locations,address);locationBar.setAlignment(Pos.CENTER_LEFT);
        VBox content = new VBox(10,header,locationBar,counts,dashboardTabs);
        setScreen(content);
        loadLocations.run();
    }

    private static long count(List<ParkingSlot> slots, ParkingSlot.Availability status) {
        return slots.stream().filter(slot -> slot.availability() == status).count();
    }

    private void setScreen(VBox content) {
        content.setPadding(new Insets(18));
        content.setMinHeight(Region.USE_PREF_SIZE);
        content.setFillWidth(true);
        boolean signIn="login-card".equals(content.getId());
        VBox wrapper=new VBox(content);wrapper.setAlignment(signIn ? Pos.CENTER : Pos.TOP_CENTER);
        wrapper.setMinHeight(Region.USE_PREF_SIZE);
        wrapper.setFillWidth(true);wrapper.setPadding(signIn ? new Insets(30) : Insets.EMPTY);
        ScrollPane scroll = new ScrollPane(wrapper);
        scroll.setId("application-scroll");
        scroll.setFitToWidth(true);scroll.setFitToHeight(signIn);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        Scene scene = new Scene(scroll, 1120, 800);
        var stylesheet = getClass().getResource("/com/vpms/styles/app.css");
        if (stylesheet != null) scene.getStylesheets().add(stylesheet.toExternalForm());
        stage.setScene(scene);
        javafx.application.Platform.runLater(() -> scroll.setVvalue(0));
    }

    private static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("heading");
        return label;
    }

    private static Label label(String text, String id) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        if (id != null) label.setId(id);
        return label;
    }

    private static Button button(String text, String id) {
        Button button = new Button(text);
        button.setId(id);
        return button;
    }

    private <T> void run(Callable<T> work, Consumer<T> success, Consumer<Throwable> failure) {
        long version = screenVersion;
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception { return work.call(); }
        };
        task.setOnSucceeded(event -> {
            if (!closed && version == screenVersion) success.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            if (!closed && version == screenVersion) failure.accept(task.getException());
        });
        workers.execute(task);
    }

    @Override
    public void close() {
        closed = true;
        signedIn = null;
        screenVersion++;
        workers.shutdownNow();
    }
}
