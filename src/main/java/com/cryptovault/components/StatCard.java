package com.cryptovault.components;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * Dashboard metric card: title, big value, optional subtitle/delta.
 */
public class StatCard extends VBox {

    private final Label titleLabel = new Label();
    private final Label valueLabel = new Label("—");
    private final Label subLabel = new Label();

    public StatCard(String title) {
        super(6);
        getStyleClass().add("stat-card");
        setPadding(new Insets(18, 20, 18, 20));
        setAlignment(Pos.CENTER_LEFT);
        setPrefWidth(240);

        titleLabel.setText(title);
        titleLabel.getStyleClass().add("stat-card-title");

        valueLabel.getStyleClass().add("stat-card-value");
        valueLabel.setFont(Font.font("Manrope", FontWeight.BOLD, 26));

        subLabel.getStyleClass().add("stat-card-sub");
        subLabel.setVisible(false);
        subLabel.setManaged(false);

        getChildren().addAll(titleLabel, valueLabel, subLabel);
    }

    public void setValue(String value) {
        valueLabel.setText(value);
    }

    public void setSubText(String text, boolean positive) {
        subLabel.setText(text);
        subLabel.getStyleClass().removeAll("delta-up", "delta-down");
        subLabel.getStyleClass().add(positive ? "delta-up" : "delta-down");
        subLabel.setVisible(true);
        subLabel.setManaged(true);
    }

    /** Neutral informational sub-label (e.g. "2 assets at cost"). */
    public void setNote(String text) {
        subLabel.setText(text);
        subLabel.getStyleClass().removeAll("delta-up", "delta-down");
        subLabel.setVisible(true);
        subLabel.setManaged(true);
    }

    public void setAccent(String cssColor) {
        valueLabel.setStyle("-fx-text-fill: " + cssColor + ";");
    }
}
