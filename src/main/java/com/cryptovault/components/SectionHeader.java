package com.cryptovault.components;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/** Section title row with optional trailing action button. */
public class SectionHeader extends HBox {

    public SectionHeader(String title) {
        this(title, null, null);
    }

    public SectionHeader(String title, String actionText, Runnable onAction) {
        super(10);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("section-header");

        Label label = new Label(title);
        label.getStyleClass().add("section-title");
        getChildren().add(label);

        Region spacer = new Region();
        HBox.setHgrow(spacer, javafx.scene.layout.Priority.ALWAYS);
        getChildren().add(spacer);

        if (actionText != null && onAction != null) {
            Button action = new Button(actionText);
            action.getStyleClass().add("btn-link");
            action.setOnAction(e -> onAction.run());
            getChildren().add(action);
        }
    }
}
