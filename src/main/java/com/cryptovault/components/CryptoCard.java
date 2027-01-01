package com.cryptovault.components;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * Market asset card: symbol badge, name, price, 24h change.
 * CryptoMarketService (Phase 5) supplies the data.
 */
public class CryptoCard extends VBox {

    public CryptoCard(String symbol, String name, String price, String change24h, boolean positive) {
        super(4);
        getStyleClass().add("crypto-card");
        setPadding(new Insets(18, 20, 18, 20));
        setPrefWidth(280);

        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);

        Label symbolBadge = new Label(symbol);
        symbolBadge.getStyleClass().add("crypto-symbol");
        symbolBadge.setFont(Font.font("Manrope", FontWeight.BOLD, 14));

        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("crypto-name");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label changeLabel = new Label(change24h);
        changeLabel.getStyleClass().add(positive ? "delta-up" : "delta-down");
        changeLabel.setFont(Font.font("Manrope", FontWeight.BOLD, 12));

        header.getChildren().addAll(symbolBadge, nameLabel, spacer, changeLabel);

        Label priceLabel = new Label(price);
        priceLabel.getStyleClass().add("crypto-price");
        priceLabel.setFont(Font.font("Manrope", FontWeight.BOLD, 22));

        getChildren().addAll(header, priceLabel);
    }
}
