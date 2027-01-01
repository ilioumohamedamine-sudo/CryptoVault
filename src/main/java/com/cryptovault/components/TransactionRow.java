package com.cryptovault.components;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Transaction line item: type badge, asset pair, amount, status, time.
 * Used by the Transactions page (Phase 7 wires real data).
 */
public class TransactionRow extends GridPane {

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("MMM d, HH:mm", java.util.Locale.US);

    public TransactionRow(String type, String asset, String amount,
                          String status, LocalDateTime when) {
        super();
        setHgap(14);
        setPadding(new Insets(12, 16, 12, 16));
        getStyleClass().add("transaction-row");
        setAlignment(Pos.CENTER_LEFT);

        Label typeBadge = new Label(type);
        typeBadge.getStyleClass().add("tx-type");
        typeBadge.setFont(Font.font("Manrope", FontWeight.BOLD, 11));

        Label assetLabel = new Label(asset);
        assetLabel.getStyleClass().add("tx-asset");
        assetLabel.setFont(Font.font("Manrope", FontWeight.BOLD, 13));

        javafx.scene.layout.VBox assetCell = new javafx.scene.layout.VBox(2, assetLabel);

        Label amountLabel = new Label(amount);
        amountLabel.getStyleClass().add("tx-amount");

        Label statusLabel = new Label(status);
        statusLabel.getStyleClass().add("tx-status");
        statusLabel.getStyleClass().add("tx-status-" + status.toLowerCase());

        Label timeLabel = new Label(when != null ? when.format(FMT) : "");
        timeLabel.getStyleClass().add("tx-time");

        add(typeBadge, 0, 0);
        add(assetCell, 1, 0);
        add(amountLabel, 2, 0);
        add(statusLabel, 3, 0);
        add(timeLabel, 4, 0);

        ColumnConstraints grow = new ColumnConstraints();
        grow.setHgrow(Priority.ALWAYS);
        getColumnConstraints().addAll(
                new ColumnConstraints(170),
                grow,
                new ColumnConstraints(140),
                new ColumnConstraints(100),
                new ColumnConstraints(140));
    }
}
