package com.cryptovault.components;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/** Centered empty-state block for lists and pages with no data yet. */
public class EmptyState extends VBox {

    public EmptyState(String glyph, String title, String message) {
        super(10);
        setAlignment(Pos.CENTER);
        setPadding(new Insets(48, 24, 48, 24));
        getStyleClass().add("empty-state");

        Label icon = new Label(glyph);
        icon.getStyleClass().add("empty-state-icon");
        icon.setFont(Font.font("Manrope", FontWeight.BOLD, 40));

        Label titleLabel = new Label(title);
        titleLabel.getStyleClass().add("empty-state-title");

        Label msg = new Label(message);
        msg.getStyleClass().add("empty-state-message");
        msg.setWrapText(true);

        getChildren().addAll(icon, titleLabel, msg);
    }
}
