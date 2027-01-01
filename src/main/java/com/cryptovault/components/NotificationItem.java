package com.cryptovault.components;

import com.cryptovault.model.Notification;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.time.format.DateTimeFormatter;

/** Row inside the notification dropdown panel. */
public class NotificationItem extends VBox {

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("MMM d, HH:mm", java.util.Locale.US);

    public NotificationItem(Notification n) {
        super(2);
        getStyleClass().add("notification-item");
        if (!n.isRead()) getStyleClass().add("notification-unread");
        setPadding(new Insets(10, 14, 10, 14));

        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);

        Label typeGlyph = new Label(glyphFor(n.getType()));
        typeGlyph.getStyleClass().add("notification-glyph");
        typeGlyph.setFont(Font.font("Manrope", FontWeight.BOLD, 12));

        Label title = new Label(n.getTitle());
        title.getStyleClass().add("notification-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label time = new Label(n.getCreatedAt() != null ? n.getCreatedAt().format(FMT) : "");
        time.getStyleClass().add("notification-time");

        header.getChildren().addAll(typeGlyph, title, spacer);
        if (n.getCategory() != null && !n.getCategory().isBlank()) {
            Label chip = new Label(n.getCategory());
            chip.getStyleClass().add("notif-category");
            header.getChildren().add(chip);
        }
        header.getChildren().add(time);

        Label msg = new Label(n.getMessage());
        msg.getStyleClass().add("notification-message");
        msg.setWrapText(true);

        getChildren().addAll(header, msg);
    }

    private String glyphFor(Notification.Type type) {
        return switch (type) {
            case TRANSACTION -> "⇄";
            case PRICE_ALERT -> "◈";
            case PRICE_MOVEMENT -> "↗";
            case SECURITY -> "⛨";
            case SYSTEM -> "●";
        };
    }
}
