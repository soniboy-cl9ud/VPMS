package com.vpms;

import com.vpms.controller.ApplicationController;
import com.vpms.service.JdbcVpmsBackend;
import javafx.application.Application;
import javafx.stage.Stage;

public final class VpmsApplication extends Application {
    private ApplicationController controller;

    @Override
    public void start(Stage stage) {
        controller = new ApplicationController(stage, new JdbcVpmsBackend());
        controller.showLogin();
        stage.show();
    }

    @Override
    public void stop() {
        if (controller != null) controller.close();
    }
}
