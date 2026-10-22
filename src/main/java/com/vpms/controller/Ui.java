package com.vpms.controller;

import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Presentation helpers; business rules remain in the service/database layer. */
final class Ui {
    private Ui() { }
    static Label note(String text) {
        var label=new Label(text);label.setWrapText(true);label.setMinHeight(Region.USE_PREF_SIZE);
        label.getStyleClass().add("muted");return label;
    }
    static Label title(String text) {
        var label=new Label(text);label.getStyleClass().add("section-title");return label;
    }
    static VBox card(Node... children) {
        var box=new VBox(8,children);box.getStyleClass().add("card");return box;
    }
    /** Size the page from its selected tab, so long reports do not stretch every page. */
    static TabPane tabs() {
        var pane=new TabPane() {
            @Override protected double computePrefHeight(double width) {
                var selected=getSelectionModel().getSelectedItem();
                var content=selected==null ? null : selected.getContent();
                return 64+(content==null ? 0 : content.prefHeight(width<0 ? -1 : Math.max(0,width-24)));
            }
        };
        pane.setMinHeight(Region.USE_PREF_SIZE);pane.setMaxHeight(Region.USE_PREF_SIZE);
        pane.getSelectionModel().selectedItemProperty().addListener((observable,old,value) -> pane.requestLayout());
        return pane;
    }
    static void fitRows(TableView<?> table,int minimum,int maximum) {
        table.setFixedCellSize(30);
        Runnable resize=() -> {
            int rows=Math.max(minimum,Math.min(maximum,table.getItems().size()));
            table.setPrefHeight(50+rows*30);table.setMinHeight(Region.USE_PREF_SIZE);
        };
        table.getItems().addListener((javafx.collections.ListChangeListener<Object>)change -> resize.run());resize.run();
    }
}
