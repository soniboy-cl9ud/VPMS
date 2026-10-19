package com.vpms;

import javafx.application.Application;

/** Separate launcher also supports IDEs running this non-modular project. */
public final class Launcher {
    private Launcher() { }

    public static void main(String[] args) {
        Application.launch(VpmsApplication.class, args);
    }
}
