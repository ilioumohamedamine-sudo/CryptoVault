package com.cryptovault.controller;

import com.cryptovault.api.MarketDataException;
import com.cryptovault.components.StatCard;
import com.cryptovault.model.CoinDetail;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.GlobalStats;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.PricePoint;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.MarketQuery;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.WatchlistService;
import com.cryptovault.service.impl.MarketServiceImpl;
import com.cryptovault.service.impl.WatchlistServiceImpl;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Crypto market explorer — global stats, searchable/sortable/filterable
 * market table with pagination, embedded asset detail view, watchlist
 * toggles. All market data via MarketService (cached, background tasks).
 */
public class MarketController implements Navigable {

    private static final int PAGE_SIZE = 8;

    // ---- overview ----
    @FXML private Label updatedLabel;
    @FXML private Label staleBadge;
    @FXML private ProgressIndicator pageLoading;
    @FXML private HBox globalStatsRow;
    @FXML private TextField searchField;
    @FXML private ToggleGroup filterGroup;
    @FXML private ToggleButton filterAll;
    @FXML private ToggleButton filterGainers;
    @FXML private ToggleButton filterLosers;
    @FXML private ToggleButton filterStable;
    @FXML private ComboBox<String> sortBox;
    @FXML private Button sortDirBtn;
    @FXML private TableView<CoinMarketData> marketTable;
    @FXML private TableColumn<CoinMarketData, String> colRank;
    @FXML private TableColumn<CoinMarketData, String> colAsset;
    @FXML private TableColumn<CoinMarketData, String> colPrice;
    @FXML private TableColumn<CoinMarketData, String> colChange1h;
    @FXML private TableColumn<CoinMarketData, String> colChange;
    @FXML private TableColumn<CoinMarketData, String> colChange7d;
    @FXML private TableColumn<CoinMarketData, String> colVolume;
    @FXML private TableColumn<CoinMarketData, String> colMcap;
    @FXML private TableColumn<CoinMarketData, String> colSupply;
    @FXML private TableColumn<CoinMarketData, String> colWatch;
    @FXML private Label marketEmpty;
    @FXML private Button prevPageBtn;
    @FXML private Button nextPageBtn;
    @FXML private Label pageLabel;
    @FXML private ScrollPane marketPane;

    // ---- detail ----
    @FXML private ScrollPane detailPane;
    @FXML private ProgressIndicator detailLoading;
    @FXML private ImageView detailLogo;
    @FXML private Label detailName;
    @FXML private Label detailSymbol;
    @FXML private Label detailRank;
    @FXML private Label detailUpdated;
    @FXML private Label detailPrice;
    @FXML private Label detailChange;
    @FXML private Button watchToggleBtn;
    @FXML private HBox detailStatsRow;
    @FXML private ToggleGroup periodGroup;
    @FXML private ToggleButton period24h;
    @FXML private ToggleButton period7d;
    @FXML private ToggleButton period30d;
    @FXML private ToggleButton period90d;
    @FXML private LineChart<Number, Number> priceChart;
    @FXML private NumberAxis chartX;
    @FXML private NumberAxis chartY;
    @FXML private Label chartEmpty;
    @FXML private Label detailDescription;
    @FXML private HBox websiteRow;
    @FXML private javafx.scene.control.Hyperlink websiteLink;

    private final MarketService marketService = new MarketServiceImpl();
    private final WatchlistService watchlistService = new WatchlistServiceImpl();
    private NavigationService navigation;

    private final ObservableList<CoinMarketData> allCoins = FXCollections.observableArrayList();
    private List<CoinMarketData> visibleCoins = List.of();
    private int currentPage = 0;
    private boolean sortDesc = true;
    private Set<Long> watchIds = Set.of();

    private CoinMarketData detailCoin;
    private CoinDetail detailData;
    private int detailDays = 1;

    private static final NumberFormat USD = NumberFormat.getCurrencyInstance(Locale.US);
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm 'UTC'", Locale.US).withZone(ZoneId.of("UTC"));

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        setupTable();
        setupChart();
        wireControls();
        loadOverview();
    }

    // ============================ SETUP ==================================

    private void setupTable() {
        colRank.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getMarketCapRank() != null ? "#" + d.getValue().getMarketCapRank() : "—"));
        colAsset.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getName() != null ? d.getValue().getName() : ""));
        colPrice.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                fmtUsd(d.getValue().getPriceUsd())));
        colChange1h.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getChange1hPct() != null ? pct(d.getValue().getChange1hPct()) : "—"));
        colChange.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getChange24hPct() != null ? pct(d.getValue().getChange24hPct()) : "—"));
        colChange7d.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getChange7dPct() != null ? pct(d.getValue().getChange7dPct()) : "—"));
        colVolume.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                fmtCompact(d.getValue().getVolume24hUsd())));
        colMcap.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                fmtCompact(d.getValue().getMarketCapUsd())));
        colSupply.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getCirculatingSupply() != null
                        ? fmtCompact(d.getValue().getCirculatingSupply())
                                + " " + (d.getValue().getSymbol() != null ? d.getValue().getSymbol() : "")
                        : "—"));
        colWatch.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(""));

        colChange1h.setCellFactory(c -> deltaCell(d ->
                d.getChange1hPct() != null && d.getChange1hPct().signum() >= 0 ? "delta-up" : "delta-down"));
        colChange.setCellFactory(c -> deltaCell(d ->
                d.getChange24hPct() != null && d.getChange24hPct().signum() >= 0 ? "delta-up" : "delta-down"));
        colChange7d.setCellFactory(c -> deltaCell(d ->
                d.getChange7dPct() != null && d.getChange7dPct().signum() >= 0 ? "delta-up" : "delta-down"));
        colAsset.setCellFactory(c -> assetCell());
        marketTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        colWatch.setCellFactory(c -> watchCell());

        marketTable.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(CoinMarketData item, boolean empty) {
                super.updateItem(item, empty);
                if (item == null || empty) {
                    setOnMouseClicked(null);
                    return;
                }
                setOnMouseClicked(e -> {
                    if (!clickedInteractive(e)) openDetail(item);
                });
            }
        });
    }

    /** True when the click landed on a button/link inside the row. */
    private boolean clickedInteractive(MouseEvent e) {
        Node n = (Node) e.getTarget();
        while (n != null && !(n instanceof TableRow)) {
            if (n instanceof Button || n instanceof javafx.scene.control.Hyperlink) return true;
            n = n.getParent();
        }
        return false;
    }

    private TableCell<CoinMarketData, String> assetCell() {
        return new TableCell<>() {
            private final HBox box = new HBox(10);
            private final ImageView logo = new ImageView();
            private final VBox texts = new VBox(1);
            private final Label name = new Label();
            private final Label symbol = new Label();

            {
                logo.setFitWidth(26); logo.setFitHeight(26);
                logo.setPreserveRatio(true);
                logo.getStyleClass().add("asset-cell-logo");
                name.setFont(Font.font("Manrope", FontWeight.SEMI_BOLD, 13));
                name.setStyle("-fx-text-fill: #F4EFE6;");
                symbol.setFont(Font.font("Manrope", 11));
                symbol.setStyle("-fx-text-fill: #9C968B;");
                texts.getChildren().addAll(name, symbol);
                box.setAlignment(Pos.CENTER_LEFT);
                box.getChildren().addAll(logo, texts);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    return;
                }
                CoinMarketData m = getTableRow().getItem();
                name.setText(m.getName() != null ? m.getName() : "—");
                symbol.setText(m.getSymbol() != null ? m.getSymbol() : "");
                logo.setImage(m.getImageUrl() != null && !m.getImageUrl().isBlank()
                        ? new Image(m.getImageUrl(), 26, 26, true, true) : null);
                setGraphic(box);
            }
        };
    }

    private TableCell<CoinMarketData, String> watchCell() {
        return new TableCell<>() {
            private final Button star = new Button("☆");
            {
                star.getStyleClass().add("watch-star");
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    return;
                }
                CoinMarketData m = getTableRow().getItem();
                boolean on = m.getCryptoId() != null && watchIds.contains(m.getCryptoId());
                star.setText(on ? "★" : "☆");
                star.getStyleClass().remove("active");
                if (on) star.getStyleClass().add("active");
                star.setOnAction(e -> toggleWatchlist(m, star));
                setGraphic(star);
            }
        };
    }

    private TableCell<CoinMarketData, String> deltaCell(
            java.util.function.Function<CoinMarketData, String> styleFn) {
        return new TableCell<>() {
            private final Label label = new Label();
            {
                label.setFont(Font.font("Manrope", FontWeight.BOLD, 12));
                label.getStyleClass().add("delta-pill");
            }
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    return;
                }
                label.setText(item);
                label.getStyleClass().removeAll("delta-up", "delta-down");
                label.getStyleClass().add(styleFn.apply(getTableRow().getItem()));
                setGraphic(label);
            }
        };
    }

    private void setupChart() {
        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        series.setName("Price");
        priceChart.getData().add(series);
        priceChart.setVerticalZeroLineVisible(false);
        priceChart.setHorizontalGridLinesVisible(true);
        priceChart.setVerticalGridLinesVisible(false);
        chartX.setTickLabelFormatter(new javafx.util.StringConverter<>() {
            @Override public String toString(Number n) {
                long sec = n.longValue();
                return java.time.Instant.ofEpochSecond(sec)
                        .atZone(ZoneId.systemDefault())
                        .format(detailDays <= 1
                                ? DateTimeFormatter.ofPattern("HH:mm", Locale.US)
                                : DateTimeFormatter.ofPattern("MMM d", Locale.US));
            }
            @Override public Number fromString(String s) { return 0; }
        });
        chartY.setTickLabelFormatter(new javafx.util.StringConverter<>() {
            @Override public String toString(Number n) {
                double v = n.doubleValue();
                if (Math.abs(v) >= 1_000_000_000) return String.format(Locale.US, "$%.1fB", v / 1e9);
                if (Math.abs(v) >= 1_000_000) return String.format(Locale.US, "$%.1fM", v / 1e6);
                if (Math.abs(v) >= 1_000) return String.format(Locale.US, "$%.1fK", v / 1e3);
                return String.format(Locale.US, "$%.2f", v);
            }
            @Override public Number fromString(String s) { return 0; }
        });
    }

    private void wireControls() {
        sortBox.getItems().setAll("Sort: Market cap", "Sort: Price", "Sort: 1h change",
                "Sort: 24h change", "Sort: 7d change",
                "Sort: Volume 24h", "Sort: Name", "Sort: Rank");
        sortBox.getSelectionModel().select("Sort: Market cap");
        searchField.textProperty().addListener((o, a, b) -> { currentPage = 0; applyQuery(); });
        sortBox.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> { currentPage = 0; applyQuery(); });
        sortDirBtn.setOnAction(e -> { sortDesc = !sortDesc; sortDirBtn.setText(sortDesc ? "↓" : "↑"); applyQuery(); });
        filterGroup.selectedToggleProperty().addListener((o, a, b) -> { currentPage = 0; applyQuery(); });

        prevPageBtn.setOnAction(e -> { currentPage--; applyQuery(); });
        nextPageBtn.setOnAction(e -> { currentPage++; applyQuery(); });

        periodGroup.selectedToggleProperty().addListener((o, a, b) -> {
            if (detailCoin == null) return;
            if (b == period24h) detailDays = 1;
            else if (b == period7d) detailDays = 7;
            else if (b == period30d) detailDays = 30;
            else if (b == period90d) detailDays = 90;
            loadDetailChart();
        });
    }

    // ============================ OVERVIEW =================================

    private void loadOverview() {
        pageLoading.setVisible(true);
        pageLoading.setManaged(true);
        Task<OverviewData> task = new Task<>() {
            @Override
            protected OverviewData call() {
                MarketOverview ov = marketService.getMarketOverview();
                Set<Long> ids = watchlistService.watchlistedCryptoIds();
                return new OverviewData(ov, ids);
            }
        };
        task.setOnSucceeded(e -> {
            OverviewData d = task.getValue();
            pageLoading.setVisible(false);
            pageLoading.setManaged(false);
            watchIds = d.watchIds();
            renderGlobalStats(d.overview().global());
            staleBadge.setVisible(d.overview().stale());
            staleBadge.setManaged(d.overview().stale());
            if (d.overview().stale()) {
                staleBadge.setTooltip(new javafx.scene.control.Tooltip(
                        "Using cached market data from "
                                + TIME_FMT.format(d.overview().fetchedAt())));
            } else {
                staleBadge.setTooltip(null);
            }
            updatedLabel.setText("Updated " + TIME_FMT.format(d.overview().fetchedAt())
                    + (d.overview().stale() ? " · cached" : ""));

            allCoins.setAll(d.overview().coins());
            for (CoinMarketData m : allCoins) {
                m.setWatchlisted(m.getCryptoId() != null && watchIds.contains(m.getCryptoId()));
            }
            applyQuery();

            // Deep link: another page asked to open a specific coin.
            String pending = navigation != null ? navigation.consumePendingCoin() : null;
            if (pending != null && !pending.isBlank()) {
                allCoins.stream()
                        .filter(c -> pending.equalsIgnoreCase(c.getSymbol())
                                || pending.equalsIgnoreCase(c.getGeckoId()))
                        .findFirst()
                        .ifPresent(c -> Platform.runLater(() -> openDetail(c)));
            }

            // Dev hook: -Dcryptovault.coin=BTC opens the detail view directly.
            String devCoin = com.cryptovault.utils.DevMode.isEnabled()
                    ? System.getProperty("cryptovault.coin", "") : "";
            if (!devCoin.isBlank()) {
                allCoins.stream()
                        .filter(c -> devCoin.equalsIgnoreCase(c.getSymbol())
                                || devCoin.equalsIgnoreCase(c.getGeckoId()))
                        .findFirst()
                        .ifPresent(c -> Platform.runLater(() -> openDetail(c)));
            }
        });
        task.setOnFailed(e -> {
            pageLoading.setVisible(false);
            pageLoading.setManaged(false);
            updatedLabel.setText("Market data unavailable — check connection.");
            allCoins.clear();
            applyQuery();
        });
        new Thread(task, "market-overview").start();
    }

    private record OverviewData(MarketOverview overview, Set<Long> watchIds) {}

    private void renderGlobalStats(GlobalStats g) {
        globalStatsRow.getChildren().clear();
        if (g == null) return;

        StatCard mcap = new StatCard("Total market cap");
        mcap.setValue(g.getTotalMarketCapUsd() != null ? fmtCompact(g.getTotalMarketCapUsd()) : "N/A");
        globalStatsRow.getChildren().add(mcap);

        StatCard vol = new StatCard("24h volume");
        vol.setValue(g.getTotalVolume24hUsd() != null ? fmtCompact(g.getTotalVolume24hUsd()) : "N/A");
        globalStatsRow.getChildren().add(vol);

        StatCard btc = new StatCard("BTC dominance");
        btc.setValue(g.getBtcDominancePct() != null
                ? String.format(Locale.US, "%.1f%%", g.getBtcDominancePct()) : "N/A");
        btc.setAccent("#D4AF6A");
        globalStatsRow.getChildren().add(btc);

        StatCard chg = new StatCard("Market change (24h)");
        if (g.getMarketChange24hPct() != null) {
            boolean up = g.getMarketChange24hPct().signum() >= 0;
            chg.setValue(String.format(Locale.US, "%+.2f%%", g.getMarketChange24hPct()));
            chg.setAccent(up ? "#5FBF8F" : "#E5786D");
            chg.setSubText(up ? "Bullish" : "Bearish", up);
        } else {
            chg.setValue("N/A");
        }
        globalStatsRow.getChildren().add(chg);

        globalStatsRow.getChildren().forEach(c -> HBox.setHgrow(c, Priority.ALWAYS));
    }

    // ============================ QUERY / PAGINATION =========================

    private MarketQuery.Filter currentFilter() {
        ToggleButton sel = (ToggleButton) filterGroup.getSelectedToggle();
        if (sel == filterGainers) return MarketQuery.Filter.GAINERS;
        if (sel == filterLosers) return MarketQuery.Filter.LOSERS;
        if (sel == filterStable) return MarketQuery.Filter.STABLECOINS;
        return MarketQuery.Filter.ALL;
    }

    private MarketQuery.SortKey currentSort() {
        String v = sortBox.getValue();
        if (v == null) return MarketQuery.SortKey.MARKET_CAP;
        return switch (v) {
            case "Sort: Price" -> MarketQuery.SortKey.PRICE;
            case "Sort: 1h change" -> MarketQuery.SortKey.CHANGE_1H;
            case "Sort: 24h change" -> MarketQuery.SortKey.CHANGE_24H;
            case "Sort: 7d change" -> MarketQuery.SortKey.CHANGE_7D;
            case "Sort: Volume 24h" -> MarketQuery.SortKey.VOLUME_24H;
            case "Sort: Name" -> MarketQuery.SortKey.NAME;
            case "Sort: Rank" -> MarketQuery.SortKey.RANK;
            default -> MarketQuery.SortKey.MARKET_CAP;
        };
    }

    private void applyQuery() {
        List<CoinMarketData> filtered = MarketQuery.search(allCoins, searchField.getText());
        filtered = MarketQuery.applyFilter(filtered, currentFilter());
        visibleCoins = MarketQuery.sort(filtered, currentSort(), sortDesc);
        paginate();
    }

    private void paginate() {
        int pages = Math.max(1, (int) Math.ceil(visibleCoins.size() / (double) PAGE_SIZE));
        currentPage = Math.min(currentPage, pages - 1);
        int from = currentPage * PAGE_SIZE;
        int to = Math.min(from + PAGE_SIZE, visibleCoins.size());
        marketTable.setItems(FXCollections.observableArrayList(visibleCoins.subList(from, to)));

        pageLabel.setText(String.format(Locale.US, "Page %d of %d · %d %s",
                currentPage + 1, pages, visibleCoins.size(),
                visibleCoins.size() == 1 ? "asset" : "assets"));
        prevPageBtn.setDisable(currentPage == 0);
        nextPageBtn.setDisable(currentPage >= pages - 1);
        marketEmpty.setVisible(visibleCoins.isEmpty());
        marketEmpty.setManaged(visibleCoins.isEmpty());
    }

    // ============================ DETAIL ====================================

    private void openDetail(CoinMarketData coin) {
        detailCoin = coin;
        detailData = null;

        detailName.setText(coin.getName() != null ? coin.getName() : coin.getSymbol());
        detailSymbol.setText(coin.getSymbol() != null ? coin.getSymbol() : "—");
        detailRank.setText(coin.getMarketCapRank() != null ? "Rank #" + coin.getMarketCapRank() : "");
        detailPrice.setText(coin.getPriceUsd() != null ? fmtUsd(coin.getPriceUsd()) : "—");
        detailChange.setText(coin.getChange24hPct() != null ? pct(coin.getChange24hPct()) : "");
        detailChange.getStyleClass().removeAll("delta-up", "delta-down");
        detailChange.getStyleClass().add(
                coin.getChange24hPct() != null && coin.getChange24hPct().signum() >= 0
                        ? "delta-up" : "delta-down");
        detailLogo.setImage(coin.getImageUrl() != null && !coin.getImageUrl().isBlank()
                ? new Image(coin.getImageUrl(), 64, 64, true, true) : null);
        detailDescription.setText("Loading description…");
        websiteRow.setVisible(false);
        websiteRow.setManaged(false);
        renderDetailStats(null);
        updateWatchButton();

        marketPane.setVisible(false);
        marketPane.setManaged(false);
        detailPane.setVisible(true);
        detailPane.setManaged(true);

        detailDays = 1;
        period24h.setSelected(true);
        loadDetailData();
    }

    @FXML private void onBackToMarket() {
        detailPane.setVisible(false);
        detailPane.setManaged(false);
        marketPane.setVisible(true);
        marketPane.setManaged(true);
        detailCoin = null;
    }

    private void loadDetailData() {
        detailLoading.setVisible(true);
        detailLoading.setManaged(true);
        Task<CoinDetail> task = new Task<>() {
            @Override
            protected CoinDetail call() {
                return marketService.getCoinDetail(detailCoin.getSymbol());
            }
        };
        task.setOnSucceeded(e -> {
            detailLoading.setVisible(false);
            detailLoading.setManaged(false);
            detailData = task.getValue();
            renderDetailStats(detailData);
            detailDescription.setText(
                    detailData.getDescription() != null && !detailData.getDescription().isBlank()
                            ? detailData.getDescription() : "No description available.");
            if (detailData.getWebsiteUrl() != null && !detailData.getWebsiteUrl().isBlank()) {
                websiteLink.setText(detailData.getWebsiteUrl());
                websiteLink.setOnAction(ev -> {
                    try {
                        java.awt.Desktop.getDesktop().browse(
                                new java.net.URI(detailData.getWebsiteUrl()));
                    } catch (Exception ex) {
                        // No browser/URI support — ignore.
                    }
                });
                websiteRow.setVisible(true);
                websiteRow.setManaged(true);
            }
            // Refresh header with authoritative values.
            if (detailData.getPriceUsd() != null) detailPrice.setText(fmtUsd(detailData.getPriceUsd()));
            if (detailData.getChange24hPct() != null) {
                detailChange.setText(pct(detailData.getChange24hPct()));
                detailChange.getStyleClass().removeAll("delta-up", "delta-down");
                detailChange.getStyleClass().add(
                        detailData.getChange24hPct().signum() >= 0 ? "delta-up" : "delta-down");
            }
            loadDetailChart();
        });
        task.setOnFailed(e -> {
            detailLoading.setVisible(false);
            detailLoading.setManaged(false);
            detailDescription.setText("Asset details are temporarily unavailable.");
            chartEmpty.setText("Historical price data is unavailable for this asset.");
            chartEmpty.setVisible(true);
            chartEmpty.setManaged(true);
        });
        new Thread(task, "coin-detail").start();
    }

    private void renderDetailStats(CoinDetail d) {
        detailStatsRow.getChildren().clear();

        CoinMarketData m = d != null ? d : detailCoin;
        addDetailStat("Market cap", m.getMarketCapUsd() != null ? fmtCompact(m.getMarketCapUsd()) : "N/A", "#D4AF6A");
        addDetailStat("Volume 24h", m.getVolume24hUsd() != null ? fmtCompact(m.getVolume24hUsd()) : "N/A", "#E8C88F");
        addDetailStat("1h change", m.getChange1hPct() != null ? pct(m.getChange1hPct()) : "N/A",
                m.getChange1hPct() != null && m.getChange1hPct().signum() >= 0 ? "#5FBF8F" : "#E5786D");
        addDetailStat("7d change", m.getChange7dPct() != null ? pct(m.getChange7dPct()) : "N/A",
                m.getChange7dPct() != null && m.getChange7dPct().signum() >= 0 ? "#5FBF8F" : "#E5786D");
        addDetailStat("Circulating supply",
                d != null && d.getCirculatingSupply() != null
                        ? fmtCompact(d.getCirculatingSupply()) + " " + (m.getSymbol() != null ? m.getSymbol() : "")
                        : "N/A", "#F4EFE6");
        addDetailStat("All-time high",
                d != null && d.getAthUsd() != null ? fmtUsd(d.getAthUsd()) : "N/A", "#5FBF8F");

        detailStatsRow.getChildren().forEach(c -> HBox.setHgrow(c, Priority.ALWAYS));
    }

    private void addDetailStat(String title, String value, String color) {
        StatCard card = new StatCard(title);
        card.setValue(value);
        card.setAccent(color);
        detailStatsRow.getChildren().add(card);
    }

    private void loadDetailChart() {
        if (detailCoin == null || detailCoin.getGeckoId() == null) {
            chartEmpty.setVisible(true);
            chartEmpty.setManaged(true);
            return;
        }
        chartEmpty.setVisible(false);
        chartEmpty.setManaged(false);
        String geckoId = detailCoin.getGeckoId();
        int days = detailDays;

        Task<List<PricePoint>> task = new Task<>() {
            @Override
            protected List<PricePoint> call() {
                return marketService.coinPriceSeries(geckoId, days);
            }
        };
        task.setOnSucceeded(e -> {
            if (detailCoin == null || !geckoId.equals(detailCoin.getGeckoId())) return;
            renderChart(task.getValue());
        });
        task.setOnFailed(e -> {
            if (detailCoin == null || !geckoId.equals(detailCoin.getGeckoId())) return;
            chartEmpty.setText("Historical price data is unavailable for this asset.");
            chartEmpty.setVisible(true);
            chartEmpty.setManaged(true);
        });
        new Thread(task, "coin-chart").start();
    }

    private void renderChart(List<PricePoint> points) {
        XYChart.Series<Number, Number> series = priceChart.getData().get(0);
        series.getData().clear();
        if (points == null || points.isEmpty()) {
            chartEmpty.setText("Historical price data is unavailable for this asset.");
            chartEmpty.setVisible(true);
            chartEmpty.setManaged(true);
            return;
        }
        chartEmpty.setVisible(false);
        chartEmpty.setManaged(false);

        int labelEvery = Math.max(1, points.size() / 6);
        for (int i = 0; i < points.size(); i++) {
            PricePoint p = points.get(i);
            XYChart.Data<Number, Number> d = new XYChart.Data<>(
                    (double) p.timestamp().getEpochSecond(), p.portfolioValueUsd().doubleValue());
            if (i % labelEvery == 0) {
                d.setXValue(p.timestamp().getEpochSecond());
                d.setExtraValue(p.timestamp().atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern(
                                detailDays <= 1 ? "HH:mm" : "MMM d", Locale.US)));
            }
            series.getData().add(d);
        }
        if (!series.getData().isEmpty()) {
            chartX.setLowerBound(series.getData().get(0).getXValue().doubleValue());
            chartX.setUpperBound(series.getData().get(series.getData().size() - 1).getXValue().doubleValue());
        }
        chartX.setTickUnit(Math.max(1.0, (chartX.getUpperBound() - chartX.getLowerBound()) / 6.0));
    }

    // ============================ WATCHLIST ================================

    private void updateWatchButton() {
        boolean on = detailCoin != null && detailCoin.getCryptoId() != null
                && watchIds.contains(detailCoin.getCryptoId());
        watchToggleBtn.setText(on ? "★  Watching" : "☆  Watch");
    }

    private void toggleWatchlist(CoinMarketData coin, Button star) {
        Task<Boolean> task = new Task<>() {
            @Override
            protected Boolean call() {
                boolean currently = coin.getCryptoId() != null && watchIds.contains(coin.getCryptoId());
                if (currently) {
                    watchlistService.remove(coin.getSymbol());
                    return false;
                }
                return watchlistService.add(coin.getSymbol());
            }
        };
        task.setOnSucceeded(e -> {
            // Recompute flags from authoritative service state.
            Set<Long> ids;
            try {
                ids = watchlistService.watchlistedCryptoIds();
            } catch (Exception ex) {
                ids = watchIds;
            }
            watchIds = ids;
            boolean on = coin.getCryptoId() != null && watchIds.contains(coin.getCryptoId());
            coin.setWatchlisted(on);
            if (star != null) {
                star.setText(on ? "★" : "☆");
                star.getStyleClass().remove("active");
                if (on) star.getStyleClass().add("active");
            }
            if (coin == detailCoin) updateWatchButton();
            marketTable.refresh();
        });
        task.setOnFailed(e -> { /* keep UI unchanged */ });
        new Thread(task, "watchlist-toggle").start();
    }

    @FXML private void onWatchToggle() {
        if (detailCoin != null) toggleWatchlist(detailCoin, null);
    }

    @FXML private void onTradeCoin() {
        if (detailCoin != null && navigation != null) {
            navigation.navigateToTrade(
                    detailCoin.getSymbol() != null ? detailCoin.getSymbol() : detailCoin.getGeckoId());
        }
    }

    // ============================ FORMAT ===================================

    private String fmtUsd(BigDecimal v) {
        if (v == null) return "—";
        // Small prices need more precision.
        if (v.compareTo(BigDecimal.ONE) < 0 && v.signum() > 0) {
            return String.format(Locale.US, "$%,.6f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return USD.format(v);
    }

    private String fmtCompact(BigDecimal v) {
        if (v == null) return "N/A";
        double d = v.doubleValue();
        if (Math.abs(d) >= 1e12) return "$" + String.format(Locale.US, "%.2fT", d / 1e12);
        if (Math.abs(d) >= 1e9) return "$" + String.format(Locale.US, "%.2fB", d / 1e9);
        if (Math.abs(d) >= 1e6) return "$" + String.format(Locale.US, "%.2fM", d / 1e6);
        if (Math.abs(d) >= 1e3) return "$" + String.format(Locale.US, "%.1fK", d / 1e3);
        return USD.format(v);
    }

    private String pct(BigDecimal v) {
        if (v == null) return "—";
        return String.format(Locale.US, "%+.2f%%", v);
    }
}
