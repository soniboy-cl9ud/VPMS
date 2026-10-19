package com.vpms;

import com.vpms.db.DatabaseHealthCheck;
import com.vpms.model.*;
import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public final class VpmsApplication extends Application {
    @Override
    public void start(Stage stage) {
        Label title = new Label("Vehicle Parking Management System");
        title.setStyle("-fx-font-size: 24px; -fx-font-weight: bold;");
        Label intro = new Label("Foundation demo • validate a vehicle and check database setup");
        TextField registration = new TextField();
        registration.setPromptText("Registration number, e.g. MH 12 AB 1234");
        ComboBox<VehicleCategory> category = new ComboBox<>();
        category.getItems().setAll(VehicleCategory.values());
        category.setValue(VehicleCategory.LIGHT_FOUR_WHEELER);
        Button validate = new Button("Validate vehicle");
        Label vehicleResult = new Label("No vehicle selected.");
        vehicleResult.setWrapText(true);
        validate.setOnAction(event -> {
            try {
                Vehicle vehicle = switch (category.getValue()) {
                    case TWO_WHEELER -> new TwoWheeler(registration.getText());
                    case LIGHT_FOUR_WHEELER -> new LightFourWheeler(registration.getText());
                    case HEAVY_FOUR_WHEELER -> new HeavyFourWheeler(registration.getText());
                };
                vehicleResult.setText(vehicle.getRegistrationNumber() + " • " + vehicle.getCategory());
            } catch (IllegalArgumentException failure) {
                vehicleResult.setText(failure.getMessage());
            }
        });

        Button checkDatabase = new Button("Check database connection");
        Label databaseResult = new Label("Database has not been checked. The demo works offline.");
        databaseResult.setWrapText(true);
        checkDatabase.setOnAction(event -> {
            checkDatabase.setDisable(true);
            databaseResult.setText("Checking database…");
            Task<Boolean> task = new Task<>() {
                @Override
                protected Boolean call() throws Exception {
                    return DatabaseHealthCheck.check();
                }
            };
            task.setOnSucceeded(done -> {
                databaseResult.setText(task.getValue()
                        ? "Connected. VPMS schema 1.0.0 is available."
                        : "Connected, but VPMS schema 1.0.0 was not found.");
                checkDatabase.setDisable(false);
            });
            task.setOnFailed(done -> {
                databaseResult.setText("Connection check failed. Follow docs/SETUP.md to check "
                        + "private configuration, MySQL and schema permissions.");
                checkDatabase.setDisable(false);
            });
            Thread worker = new Thread(task, "vpms-database-check");
            worker.setDaemon(true);
            worker.start();
        });

        Label scope = new Label("This milestone validates input only. Parking entries, login, "
                + "billing and reports will be added in later milestones.");
        scope.setWrapText(true);
        VBox root = new VBox(16, title, intro, new Separator(), category, registration,
                validate, vehicleResult, new Separator(), checkDatabase, databaseResult, scope);
        root.setPadding(new Insets(28));
        stage.setTitle("VPMS | Foundation");
        stage.setScene(new Scene(root, 740, 540));
        stage.setMinWidth(620);
        stage.setMinHeight(540);
        stage.show();
    }
}
