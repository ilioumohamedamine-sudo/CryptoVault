package com.cryptovault.controller;

import com.cryptovault.model.CoinMarketData;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.WatchlistService;
import com.cryptovault.service.impl.WatchlistServiceImpl;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.input.MouseEvent;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Watchlist page — live quotes for the session user's tracked assets. */
public class WatchlistController implements Navigable {

    @FXML private Label subtitleLabel;
    @FXML private ProgressIndicator pageLoading;
    @FXML private TableView<CoinMarketData> watchTable;
    @FXML private TableColumn<CoinMarketData, String> colAsset;
    @FXML private TableColumn<CoinMarketData, String> colPrice;
    @FXML private TableColumn<CoinMarketData, String> colChange;
    @FXML private TableColumn<CoinMarketData, String> colMcap;
    @FXML private TableColumn<CoinMarketData, String> colAdded;
    @FXML private TableColumn<CoinMarketData, String> colActions;
    @FXML private Label emptyLabel;

    private final WatchlistService watchlistService = new WatchlistServiceImpl();
    private NavigationService navigation;

    private static final NumberFormat USD = NumberFormat.getCurrencyInstance(Locale.US);
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US);

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        setupTable();
        load();
    }

    private void setupTable() {
        colAsset.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                (d.getValue().getSymbol() != null ? d.getValue().getSymbol() : "?")
                        + " · " + (d.getValue().getName() != null ? d.getValue().getName() : "")));
        colPrice.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getPriceUsd() != null ? usd(d.getValue().getPriceUsd()) : "—"));
        colChange.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getChange24hPct() != null ? pct(d.getValue().getChange24hPct()) : "—"));
        colMcap.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getMarketCapUsd() != null ? compact(d.getValue().getMarketCapUsd()) : "—"));
        colAdded.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty("—"));
        colActions.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(""));
        watchTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        watchTable.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(CoinMarketData item, boolean empty) {
                super.updateItem(item, empty);
                if (item == null || empty) {
                    setOnMouseClicked(null);
                    return;
                }
                setOnMouseClicked(e -> {
                    if (navigation != null && !clickedInteractive(e)) {
                        navigation.navigateToCoin(item.getSymbol());
                    }
                });
            }
        });

        colChange.setCellFactory(c -> new TableCell<>() {
            private final Label label = new Label();
            {
                label.setFont(Font.font("Manrope", FontWeight.BOLD, 12));
            }
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    return;
                }
                CoinMarketData m = getTableRow().getItem();
                label.setText(item);
                label.getStyleClass().removeAll("delta-up", "delta-down");
                if (m.getChange24hPct() != null) {
                    label.getStyleClass().add(m.getChange24hPct().signum() >= 0 ? "delta-up" : "delta-down");
                }
                setGraphic(label);
            }
        });

        colActions.setCellFactory(c -> new TableCell<>() {
            private final Button removeBtn = new Button("Remove");
            {
                removeBtn.getStyleClass().add("btn-danger");
                removeBtn.setStyle("-fx-font-size: 11px; -fx-padding: 4 10;");
            }
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    return;
                }
                CoinMarketData m = getTableRow().getItem();
                removeBtn.setOnAction(e -> remove(m));
                setGraphic(removeBtn);
            }
        });
    }

    /** True when the click landed on a button inside the row. */
    private boolean clickedInteractive(MouseEvent e) {
        Node n = (Node) e.getTarget();
        while (n != null && !(n instanceof TableRow)) {
            if (n instanceof Button) return true;
            n = n.getParent();
        }
        return false;
    }

    private void load() {
        pageLoading.setVisible(true);
        pageLoading.setManaged(true);
        Task<List<CoinMarketData>> task = new Task<>() {
            @Override
            protected List<CoinMarketData> call() {
                return watchlistService.watchlistQuotes();
            }
        };
        task.setOnSucceeded(e -> {
            pageLoading.setVisible(false);
            pageLoading.setManaged(false);
            List<CoinMarketData> quotes = task.getValue();
            watchTable.setItems(FXCollections.observableArrayList(quotes));
            boolean empty = quotes.isEmpty();
            emptyLabel.setVisible(empty);
            emptyLabel.setManaged(empty);
            subtitleLabel.setText(quotes.size() + (quotes.size() == 1 ? " asset tracked" : " assets tracked"));
        });
        task.setOnFailed(e -> {
            pageLoading.setVisible(false);
            pageLoading.setManaged(false);
            subtitleLabel.setText("Could not load watchlist.");
        });
        new Thread(task, "watchlist-load").start();
    }

    private void remove(CoinMarketData coin) {
        Task<Boolean> task = new Task<>() {
            @Override
            protected Boolean call() {
                return watchlistService.remove(coin.getSymbol());
            }
        };
        task.setOnSucceeded(e -> load());
        new Thread(task, "watchlist-remove").start();
    }

    @FXML private void goMarket() {
        navigation.navigate(NavigationService.Page.MARKET);
    }

    private String usd(BigDecimal v) {
        if (v == null) return "—";
        if (v.compareTo(BigDecimal.ONE) < 0 && v.signum() > 0) {
            return String.format(Locale.US, "$%,.6f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return USD.format(v);
    }

    private String compact(BigDecimal v) {
        if (v == null) return "—";
        double d = v.doubleValue();
        if (Math.abs(d) >= 1e9) return String.format(Locale.US, "$%.2fB", d / 1e9);
        if (Math.abs(d) >= 1e6) return String.format(Locale.US, "$%.2fM", d / 1e6);
        if (Math.abs(d) >= 1e3) return String.format(Locale.US, "$%.1fK", d / 1e3);
        return USD.format(v);
    }

    private String pct(BigDecimal v) {
        return String.format(Locale.US, "%+.2f%%", v);
    }
}
