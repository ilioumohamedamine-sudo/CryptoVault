package com.cryptovault.components;

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * Sidebar navigation entry: icon glyph + label. Supports collapsed
 * (icon-only) mode and an active highlight state.
 */
public class SidebarItem extends Button {

    private final Label iconLabel = new Label();
    private final Label textLabel = new Label();
    private boolean active;
    private boolean collapsed;

    public SidebarItem(String iconGlyph, String text) {
        super();
        getStyleClass().add("sidebar-item");
        setMaxWidth(Double.MAX_VALUE);
        setAlignment(Pos.CENTER_LEFT);

        iconLabel.setText(iconGlyph);
        iconLabel.getStyleClass().add("sidebar-item-icon");
        iconLabel.setFont(Font.font("Manrope", FontWeight.BOLD, 18));
        iconLabel.setMinWidth(26);

        textLabel.setText(text);
        textLabel.getStyleClass().add("sidebar-item-text");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox row = new HBox(12, iconLabel, textLabel, spacer);
        row.setAlignment(Pos.CENTER_LEFT);
        setGraphic(row);
        setText(null);
    }

    public void setActive(boolean active) {
        this.active = active;
        getStyleClass().remove("sidebar-item-active");
        if (active) getStyleClass().add("sidebar-item-active");
    }

    public boolean isActive() {
        return active;
    }

    /** Icon-only mode for the collapsed sidebar. */
    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
        textLabel.setVisible(!collapsed);
        textLabel.setManaged(!collapsed);
        setTooltip(collapsed
                ? new javafx.scene.control.Tooltip(textLabel.getText())
                : null);
    }

    public String getItemText() {
        return textLabel.getText();
    }
}
