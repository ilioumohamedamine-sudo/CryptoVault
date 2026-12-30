package com.cryptovault.components;

import javafx.geometry.Pos;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.StackPane;

/** Branded loading spinner sized for page-level and inline use. */
public class LoadingIndicator extends StackPane {

    private final ProgressIndicator spinner = new ProgressIndicator();

    public LoadingIndicator() {
        this(48);
    }

    public LoadingIndicator(double size) {
        setAlignment(Pos.CENTER);
        getStyleClass().add("loading-indicator");
        spinner.setPrefSize(size, size);
        spinner.setMinSize(size, size);
        spinner.getStyleClass().add("thin-progress");
        getChildren().add(spinner);
    }
}
