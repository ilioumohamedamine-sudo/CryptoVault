package com.cryptovault.controller;

import com.cryptovault.components.StatCard;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.GlobalStats;
import com.cryptovault.model.MarketOverview;
import com.cryptovault.model.PortfolioSummary;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.PortfolioService;
import com.cryptovault.service.impl.MarketServiceImpl;
import com.cryptovault.service.impl.PortfolioServiceImpl;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.Node;
import javafx.scene.control.TableView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Home — market-oriented landing page: global crypto stats, top
 * gainers/losers, a top-10 rankings preview and the user's portfolio
 * summary. All market data comes from {@link MarketService}; portfolio
 * figures from {@link PortfolioService}. Nothing is fabricated —
 * missing API fields render as N/A.
 */
public class HomeController implements Navigable {

    private static final int PREVIEW_SIZE = 8;
    private static final int MOVER_COUNT = 3;

    @FXML private Label updatedLabel;
    @FXML private Label staleBadge;
    @FXML private Label errorLabel;
    @FXML private javafx.scene.control.ProgressIndicator pageLoading;
    @FXML private HBox globalStatsRow;
    @FXML private VBox gainersBox;
    @FXML private VBox losersBox;
    @FXML private Label gainersEmpty;
    @FXML private Label losersEmpty;
    @FXML private TableView<CoinMarketData> topTable;
    @FXML private TableColumn<CoinMarketData, String> colRank;
    @FXML private TableColumn<CoinMarketData, String> colAsset;
    @FXML private TableColumn<CoinMarketData, String> colPrice;
    @FXML private TableColumn<CoinMarketData, String> colChange;
    @FXML private TableColumn<CoinMarketData, String> colMcap;
    @FXML private Label pfValue;
    @FXML private Label pfInvested;
    @FXML private Label pfPl;
    @FXML private Label pfCounts;
    @FXML private javafx.scene.chart.LineChart<Number, Number> sparkChart;

    private final MarketService marketService = new MarketServiceImpl();
    private final PortfolioService portfolioService = new PortfolioServiceImpl();
    private NavigationService navigation;

    private static final NumberFormat USD = NumberFormat.getCurrencyInstance(Locale.US);
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm 'UTC'", Locale.US).withZone(ZoneOffset.UTC);

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        setupTable();
        load();
    }

    // ============================ LOAD =====================================

    private record HomeData(MarketOverview overview, PortfolioSummary portfolio,
                            boolean marketFailed) {}

    private void load() {
        pageLoading.setVisible(true);
        pageLoading.setManaged(true);
        Task<HomeData> task = new Task<>() {
            @Override
            protected HomeData call() {
                MarketOverview ov = null;
                boolean failed = false;
                try {
                    ov = marketService.getMarketOverview();
                } catch (Exception e) {
                    failed = true; // market down — portfolio card still renders
                }
                PortfolioSummary pf = null;
                try {
                    pf = portfolioService.getSummary();
                } catch (Exception ignored) { /* unauthenticated/offline */ }
                return new HomeData(ov, pf, failed);
            }
        };
        task.setOnSucceeded(e -> {
            pageLoading.setVisible(false);
            pageLoading.setManaged(false);
            HomeData d = task.getValue();
            errorLabel.setVisible(d.marketFailed() || d.overview() == null);
            errorLabel.setManaged(d.marketFailed() || d.overview() == null);
            if (d.overview() != null) {
                renderGlobalStats(d.overview().global());
                boolean stale = d.overview().stale() || marketService.isStale();
                staleBadge.setVisible(stale);
                staleBadge.setManaged(stale);
                if (stale) {
                    staleBadge.setTooltip(new javafx.scene.control.Tooltip(
                            "Using cached market data from "
                                    + TIME_FMT.format(d.overview().fetchedAt())));
                } else {
                    staleBadge.setTooltip(null);
                }
                updatedLabel.setText("Updated " + TIME_FMT.format(d.overview().fetchedAt())
                        + (stale ? " · cached" : ""));
                renderMovers(d.overview().coins());
                renderTop(d.overview().coins());
            } else {
                updatedLabel.setText("Market data unavailable.");
            }
            renderPortfolio(d.portfolio());
        });
        task.setOnFailed(e -> {
            pageLoading.setVisible(false);
            pageLoading.setManaged(false);
            errorLabel.setVisible(true);
            errorLabel.setManaged(true);
            updatedLabel.setText("Could not load home data.");
        });
        new Thread(task, "home-load").start();
    }

    // ============================ RENDER ===================================

    private void renderGlobalStats(GlobalStats g) {
        globalStatsRow.getChildren().clear();
        if (g == null) return;

        StatCard mcap = new StatCard("Total market cap");
        mcap.setValue(g.getTotalMarketCapUsd() != null ? compact(g.getTotalMarketCapUsd()) : "N/A");
        globalStatsRow.getChildren().add(mcap);

        StatCard vol = new StatCard("24h volume");
        vol.setValue(g.getTotalVolume24hUsd() != null ? compact(g.getTotalVolume24hUsd()) : "N/A");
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

    private void renderMovers(List<CoinMarketData> coins) {
        List<CoinMarketData> priced = coins == null ? List.of() : coins.stream()
                .filter(c -> c.getChange24hPct() != null).toList();

        List<CoinMarketData> gainers = priced.stream()
                .sorted(Comparator.comparing(CoinMarketData::getChange24hPct).reversed())
                .limit(MOVER_COUNT).toList();
        List<CoinMarketData> losers = priced.stream()
                .sorted(Comparator.comparing(CoinMarketData::getChange24hPct))
                .limit(MOVER_COUNT).toList();

        gainersBox.getChildren().setAll(gainers.stream().map(this::moverRow).toList());
        losersBox.getChildren().setAll(losers.stream().map(this::moverRow).toList());
        gainersEmpty.setVisible(gainers.isEmpty());
        gainersEmpty.setManaged(gainers.isEmpty());
        losersEmpty.setVisible(losers.isEmpty());
        losersEmpty.setManaged(losers.isEmpty());
    }

    private Node moverRow(CoinMarketData m) {
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setStyle("-fx-cursor: hand; -fx-padding: 6 4; -fx-background-radius: 8;");
        row.setOnMouseClicked(e -> navigation.navigateToCoin(
                m.getSymbol() != null ? m.getSymbol() : m.getGeckoId()));

        Label name = new Label((m.getSymbol() != null ? m.getSymbol() : "?")
                + " · " + (m.getName() != null ? m.getName() : ""));
        name.setFont(Font.font("Manrope", FontWeight.SEMI_BOLD, 13));
        name.setStyle("-fx-text-fill: #F4EFE6;");

        Label chg = new Label(String.format(Locale.US, "%+.2f%%", m.getChange24hPct()));
        chg.setFont(Font.font("Manrope", FontWeight.BOLD, 12));
        chg.getStyleClass().add(m.getChange24hPct().signum() >= 0 ? "delta-up" : "delta-down");

        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        row.getChildren().addAll(name, spacer, chg);
        return row;
    }

    private void renderTop(List<CoinMarketData> coins) {
        List<CoinMarketData> ranked = coins == null ? List.of() : coins.stream()
                .sorted(Comparator.comparing(CoinMarketData::getMarketCapRank,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .limit(PREVIEW_SIZE).toList();
        topTable.setItems(FXCollections.observableArrayList(ranked));
    }

    private void setupTable() {
        colRank.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getMarketCapRank() != null ? "#" + d.getValue().getMarketCapRank() : "—"));
        colAsset.setCellValueFactory(d -> new SimpleStringProperty(
                (d.getValue().getName() != null ? d.getValue().getName() : "")
                        + " (" + (d.getValue().getSymbol() != null ? d.getValue().getSymbol() : "?") + ")"));
        colPrice.setCellValueFactory(d -> new SimpleStringProperty(usd(d.getValue().getPriceUsd())));
        colChange.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getChange24hPct() != null ? pct(d.getValue().getChange24hPct()) : "—"));
        colMcap.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getMarketCapUsd() != null ? compact(d.getValue().getMarketCapUsd()) : "—"));
        topTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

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

        topTable.setRowFactory(tv -> new TableRow<>() {
            @Override
            protected void updateItem(CoinMarketData item, boolean empty) {
                super.updateItem(item, empty);
                if (item == null || empty) {
                    setOnMouseClicked(null);
                    return;
                }
                setOnMouseClicked(e -> {
                    if (!clickedInteractive(e)) {
                        navigation.navigateToCoin(
                                item.getSymbol() != null ? item.getSymbol() : item.getGeckoId());
                    }
                });
            }
        });
    }

    private boolean clickedInteractive(MouseEvent e) {
        javafx.scene.Node n = (javafx.scene.Node) e.getTarget();
        while (n != null && !(n instanceof TableRow)) {
            if (n instanceof Button || n instanceof javafx.scene.control.Hyperlink) return true;
            n = n.getParent();
        }
        return false;
    }

    private void renderPortfolio(PortfolioSummary p) {
        if (p == null) {
            pfValue.setText("—"); pfInvested.setText("—"); pfPl.setText("—"); pfCounts.setText("—");
            return;
        }
        pfValue.setText(usd(p.getTotalValueUsd()));
        pfInvested.setText(usd(p.getTotalInvestedUsd()));
        pfPl.setText(usd(p.getUnrealizedPlUsd())
                + " (" + (p.getUnrealizedPlPct() != null
                        ? p.getUnrealizedPlPct().toPlainString() + "%" : "—") + ")");
        pfPl.setStyle("-fx-text-fill:" + (p.getUnrealizedPlUsd().signum() >= 0 ? "#5FBF8F" : "#E5786D") + ";");
        pfCounts.setText(p.getCryptoCount() + " assets · " + p.getWalletCount() + " wallets");
        loadSparkline();
    }

    /** Mini portfolio-value sparkline (last 30 days of snapshots). */
    private void loadSparkline() {
        if (sparkChart == null) return;
        sparkChart.getData().clear();
        Task<java.util.List<com.cryptovault.model.PricePoint>> task = new Task<>() {
            @Override protected java.util.List<com.cryptovault.model.PricePoint> call() {
                try {
                    return new com.cryptovault.service.impl.PortfolioAnalyticsServiceImpl()
                            .portfolioSeries(java.time.LocalDateTime.now()
                                    .minusDays(30), java.time.LocalDateTime.now());
                } catch (RuntimeException ex) {
                    return java.util.List.of();
                }
            }
        };
        task.setOnSucceeded(e -> {
            var pts = task.getValue();
            if (pts.size() < 2) return;
            javafx.scene.chart.XYChart.Series<Number, Number> s =
                    new javafx.scene.chart.XYChart.Series<>();
            double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
            for (var pt : pts) {
                double v = pt.portfolioValueUsd().doubleValue();
                min = Math.min(min, v); max = Math.max(max, v);
                s.getData().add(new javafx.scene.chart.XYChart.Data<>(
                        pt.timestamp().toEpochMilli(), v));
            }
            double pad = Math.max((max - min) * 0.15, 1);
            long tMin = pts.stream().mapToLong(p -> p.timestamp().toEpochMilli()).min().orElse(0);
            long tMax = pts.stream().mapToLong(p -> p.timestamp().toEpochMilli()).max().orElse(1);
            javafx.scene.chart.NumberAxis x = (javafx.scene.chart.NumberAxis) sparkChart.getXAxis();
            javafx.scene.chart.NumberAxis y = (javafx.scene.chart.NumberAxis) sparkChart.getYAxis();
            x.setAutoRanging(false); y.setAutoRanging(false);
            x.setLowerBound(tMin); x.setUpperBound(tMax);
            y.setLowerBound(min - pad); y.setUpperBound(max + pad);
            x.setTickUnit(Math.max(1, (tMax - tMin) / 5));
            y.setTickUnit(Math.max(1, (max - min) / 4));
            x.setTickLabelsVisible(false); y.setTickLabelsVisible(false);
            x.setTickMarkVisible(false); y.setTickMarkVisible(false);
            s.nodeProperty().addListener((o, a, n) -> {
                if (n != null) n.setStyle("-fx-stroke: #D4AF6A;");
            });
            sparkChart.getData().add(s);
        });
        new Thread(task, "home-sparkline").start();
    }

    // ============================ NAV / FORMAT ==============================

    @FXML private void goMarket() { navigation.navigate(NavigationService.Page.MARKET); }
    @FXML private void goPortfolio() { navigation.navigate(NavigationService.Page.DASHBOARD); }
    @FXML private void goTrading() { navigation.navigate(NavigationService.Page.TRADING); }

    private String usd(BigDecimal v) {
        if (v == null) return "—";
        if (v.compareTo(BigDecimal.ONE) < 0 && v.signum() > 0) {
            return String.format(Locale.US, "$%,.6f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return USD.format(v);
    }

    private String compact(BigDecimal v) {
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
