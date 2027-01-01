package com.cryptovault.controller;

import com.cryptovault.components.SectionHeader;
import com.cryptovault.components.StatCard;
import com.cryptovault.components.TransactionRow;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.PortfolioSummary;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.Transaction;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.PortfolioService;
import com.cryptovault.service.impl.PortfolioServiceImpl;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * User dashboard — live portfolio stats, performance chart, asset table,
 * recent transactions. All data via PortfolioService (user-scoped).
 */
public class DashboardController implements Navigable {

    @FXML private Label greetingLabel;
    @FXML private Label dateLabel;
    @FXML private Label staleBadge;
    @FXML private StackPane pageLoading;
    @FXML private HBox statsRow;
    @FXML private ToggleGroup rangeGroup;
    @FXML private ToggleButton range7d;
    @FXML private ToggleButton range30d;
    @FXML private ToggleButton range90d;
    @FXML private LineChart<Number, Number> perfChart;
    @FXML private NumberAxis xAxis;
    @FXML private NumberAxis yAxis;
    @FXML private Label chartEmpty;
    @FXML private ProgressIndicator chartLoading;
    @FXML private TableView<AssetHolding> assetsTable;
    @FXML private TableColumn<AssetHolding, String> colAsset;
    @FXML private TableColumn<AssetHolding, String> colQty;
    @FXML private TableColumn<AssetHolding, String> colPrice;
    @FXML private TableColumn<AssetHolding, String> colValue;
    @FXML private TableColumn<AssetHolding, String> col24h;
    @FXML private TableColumn<AssetHolding, String> colPl;
    @FXML private TextField assetSearch;
    @FXML private ComboBox<String> assetSort;
    @FXML private Label assetsEmpty;
    @FXML private VBox txList;
    @FXML private Label txEmpty;

    private final PortfolioService portfolioService = new PortfolioServiceImpl();
    private NavigationService navigation;

    private PortfolioSummary summary;
    private ObservableList<AssetHolding> allAssets;
    private FilteredList<AssetHolding> filteredAssets;
    private int selectedDays = 7;

    private static final NumberFormat USD = NumberFormat.getCurrencyInstance(Locale.US);
    private static final NumberFormat PLAIN = NumberFormat.getNumberInstance(Locale.US);

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        setupGreeting();
        setupAssetsTable();
        setupChartControls();
        loadAll();
    }

    // ============================ SETUP ==================================

    private void setupGreeting() {
        var u = SessionManager.currentUser();
        int hour = LocalDate.now().getDayOfWeek() != null
                ? java.time.LocalTime.now().getHour() : 12;
        String part = hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
        greetingLabel.setText(part + ", " + (u.getFullName() != null && !u.getFullName().isBlank()
                ? u.getFullName().split(" ")[0] : u.getUsername()));
        dateLabel.setText(LocalDate.now().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                + ", " + LocalDate.now().format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)));
    }

    private void setupAssetsTable() {
        colAsset.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getName() + "  ·  " + d.getValue().getSymbol()));
        colQty.setCellValueFactory(d -> new SimpleStringProperty(fmtQty(d.getValue().getQuantity())));
        colPrice.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().isPriceAvailable() ? usd(d.getValue().getCurrentPrice()) : "—"));
        colValue.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().isPriceAvailable() ? usd(d.getValue().getCurrentValue()) : "—"));
        col24h.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getChange24hPct() != null ? pct(d.getValue().getChange24hPct()) : "—"));
        colPl.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().isPriceAvailable() ? usd(d.getValue().getUnrealizedPl()) : "—"));

        col24h.setCellFactory(c -> coloredCell(d ->
                d.getChange24hPct() != null && d.getChange24hPct().signum() >= 0
                        ? "delta-up" : "delta-down"));
        colPl.setCellFactory(c -> coloredCell(d ->
                d.getUnrealizedPl() != null && d.getUnrealizedPl().signum() >= 0
                        ? "delta-up" : "delta-down"));

        assetSort.getItems().setAll("Sort: Value", "Sort: Name", "Sort: Performance");
        assetSort.getSelectionModel().select("Sort: Value");
        assetSearch.textProperty().addListener((o, a, b) -> applyAssetFilter());
        assetSort.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> applyAssetSort());
        // Unconstrained: columns keep readable widths and the table scrolls
        // horizontally on narrow windows instead of truncating headers/cells.
        assetsTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
    }

    private TableCell<AssetHolding, String> coloredCell(java.util.function.Function<AssetHolding, String> styleFn) {
        return new TableCell<>() {
            private final Label label = new Label();
            {
                label.setFont(javafx.scene.text.Font.font("Manrope", 12));
                label.getStyleClass().add("tx-amount");
            }
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    return;
                }
                AssetHolding h = getTableRow().getItem();
                label.setText(item);
                label.getStyleClass().removeAll("delta-up", "delta-down");
                label.getStyleClass().add(styleFn.apply(h));
                setGraphic(label);
            }
        };
    }

    private void setupChartControls() {
        rangeGroup.selectedToggleProperty().addListener((o, a, b) -> {
            if (b == range7d) selectedDays = 7;
            else if (b == range30d) selectedDays = 30;
            else if (b == range90d) selectedDays = 90;
            loadPerformance();
        });
        // Series created once.
        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        series.setName("Portfolio");
        perfChart.getData().add(series);
        // Manual time bounds — auto-range would override them on data changes.
        xAxis.setAutoRanging(false);
        styleChart();
    }

    private void styleChart() {
        perfChart.lookupAll(".axis-label").forEach(n ->
                n.setStyle("-fx-text-fill: #9C968B; -fx-font-size: 11px;"));
        perfChart.lookupAll(".tick-label").forEach(n ->
                n.setStyle("-fx-text-fill: #9C968B; -fx-font-size: 10px;"));
        perfChart.setVerticalZeroLineVisible(false);
        perfChart.setHorizontalGridLinesVisible(true);
        perfChart.setVerticalGridLinesVisible(false);
    }

    // ============================ DATA ===================================

    private void loadAll() {
        pageLoading.setVisible(true);
        pageLoading.setManaged(true);
        chartLoading.setVisible(true);
        chartLoading.setManaged(true);

        Task<DashboardData> task = new Task<>() {
            @Override
            protected DashboardData call() {
                PortfolioSummary s = portfolioService.getSummary();
                List<Transaction> txs = portfolioService.recentTransactions(8);
                List<PricePoint> perf = portfolioService.performanceSeries(selectedDays);
                boolean stale = portfolioService.isMarketDataStale();
                return new DashboardData(s, txs, perf, stale);
            }
        };
        task.setOnSucceeded(e -> {
            DashboardData d = task.getValue();
            summary = d.summary();
            renderStats(d.summary());
            renderAssets(d.summary().getHoldings());
            renderTransactions(d.transactions());
            staleBadge.setVisible(d.stale());
            staleBadge.setManaged(d.stale());
            renderPerformance(d.performance());
            pageLoading.setVisible(false);
            pageLoading.setManaged(false);
            chartLoading.setVisible(false);
            chartLoading.setManaged(false);
        });
        task.setOnFailed(e -> {
            pageLoading.setVisible(false);
            pageLoading.setManaged(false);
            chartLoading.setVisible(false);
            chartLoading.setManaged(false);
            chartEmpty.setText("Could not load portfolio data. Check your connection.");
            chartEmpty.setVisible(true);
            chartEmpty.setManaged(true);
        });
        new Thread(task, "dashboard-load").start();
    }

    private void loadPerformance() {
        chartLoading.setVisible(true);
        chartLoading.setManaged(true);
        chartEmpty.setVisible(false);
        chartEmpty.setManaged(false);
        Task<List<PricePoint>> task = new Task<>() {
            @Override
            protected List<PricePoint> call() {
                return portfolioService.performanceSeries(selectedDays);
            }
        };
        task.setOnSucceeded(e -> {
            chartLoading.setVisible(false);
            chartLoading.setManaged(false);
            renderPerformance(task.getValue());
        });
        task.setOnFailed(e -> {
            chartLoading.setVisible(false);
            chartLoading.setManaged(false);
            chartEmpty.setText("Performance data unavailable.");
            chartEmpty.setVisible(true);
            chartEmpty.setManaged(true);
        });
        new Thread(task, "perf-load").start();
    }

    private record DashboardData(PortfolioSummary summary, List<Transaction> transactions,
                                 List<PricePoint> performance, boolean stale) {}

    // ============================ RENDER =================================

    private void renderStats(PortfolioSummary s) {
        statsRow.getChildren().clear();

        StatCard value = new StatCard("Total portfolio value");
        long unpriced = s.getHoldings().stream().filter(h -> !h.isPriceAvailable()).count();
        value.setValue(s.getHoldings().isEmpty() ? "—" : usd(s.getTotalValueUsd()));
        if (unpriced > 0) {
            value.setNote(unpriced + (unpriced == 1 ? " asset" : " assets") + " unpriced — valued at cost");
        }
        value.setAccent("#F4EFE6");
        statsRow.getChildren().add(value);

        StatCard invested = new StatCard("Total invested");
        invested.setValue(usd(s.getTotalInvestedUsd()));
        invested.setSubText(plural(s.getCryptoCount(), "asset", "assets")
                + " · " + plural(s.getWalletCount(), "wallet", "wallets"), true);
        statsRow.getChildren().add(invested);

        StatCard pl = new StatCard("Unrealized P/L");
        boolean positive = s.getUnrealizedPlUsd().signum() >= 0;
        pl.setValue((positive ? "+" : "") + usd(s.getUnrealizedPlUsd()));
        pl.setAccent(positive ? "#5FBF8F" : "#E5786D");
        // pct() already carries the sign — prefixing "+" here produced "++0.00%".
        pl.setSubText(pct(s.getUnrealizedPlPct()), positive);
        statsRow.getChildren().add(pl);

        StatCard count = new StatCard("Holdings");
        count.setValue(String.valueOf(s.getCryptoCount()));
        count.setSubText(plural(s.getWalletCount(), "active wallet", "active wallets"), true);
        count.setAccent("#E8C88F");
        statsRow.getChildren().add(count);

        statsRow.getChildren().forEach(c -> HBox.setHgrow(c, Priority.ALWAYS));
    }

    private void renderAssets(List<AssetHolding> holdings) {
        allAssets = FXCollections.observableArrayList(holdings);
        filteredAssets = new FilteredList<>(allAssets, h -> true);
        assetsTable.setItems(filteredAssets);
        applyAssetFilter();
        applyAssetSort();

        boolean empty = holdings.isEmpty();
        assetsEmpty.setVisible(empty);
        assetsEmpty.setManaged(empty);
    }

    private void applyAssetFilter() {
        String q = assetSearch.getText() == null ? "" : assetSearch.getText().trim().toLowerCase();
        filteredAssets.setPredicate(h -> q.isEmpty()
                || (h.getSymbol() + " " + h.getName()).toLowerCase().contains(q));
    }

    private void applyAssetSort() {
        String sel = assetSort.getValue() == null ? "Sort: Value" : assetSort.getValue();
        Comparator<AssetHolding> cmp = switch (sel) {
            case "Sort: Name" -> Comparator.comparing(AssetHolding::getName,
                    String.CASE_INSENSITIVE_ORDER);
            case "Sort: Performance" -> Comparator.comparing(
                    (AssetHolding h) -> h.getUnrealizedPlPct() != null ? h.getUnrealizedPlPct() : BigDecimal.ZERO);
            default -> Comparator.comparing(
                    (AssetHolding h) -> h.getCurrentValue() != null ? h.getCurrentValue() : BigDecimal.ZERO).reversed();
        };
        // FilteredList does not support FXCollections.sort (setAll is
        // unsupported) — sort the backing list; the filtered view follows.
        FXCollections.sort(allAssets, cmp);
    }

    private void renderTransactions(List<Transaction> txs) {
        txList.getChildren().clear();
        if (txs.isEmpty()) {
            txEmpty.setVisible(true);
            txEmpty.setManaged(true);
            return;
        }
        txEmpty.setVisible(false);
        txEmpty.setManaged(false);

        for (Transaction t : txs) {
            String statusLabel = switch (t.getStatus()) {
                case "COMPLETED" -> "Completed";
                case "PENDING" -> "Pending";
                case "FAILED" -> "Failed";
                default -> t.getStatus();
            };
            TransactionRow row = new TransactionRow(
                    com.cryptovault.utils.TransactionLabels.typeLabel(t),
                    (t.getCryptoSymbol() != null ? t.getCryptoSymbol() : "?")
                            + " · " + fmtQty(t.getQuantity()),
                    usd(t.getTotalAmount()),
                    statusLabel,
                    t.getCreatedAt());
            txList.getChildren().add(row);
        }
    }

    private void renderPerformance(List<PricePoint> points) {
        XYChart.Series<Number, Number> series = perfChart.getData().get(0);
        series.getData().clear();

        if (points == null || points.size() < 2) {
            chartEmpty.setText("Not enough historical market data for your holdings yet.\n"
                    + "Performance appears once at least two snapshots exist.");
            chartEmpty.setVisible(true);
            chartEmpty.setManaged(true);
            perfChart.setVisible(false);
            perfChart.setManaged(false);
            xAxis.setLowerBound(0);
            xAxis.setUpperBound(1);
            xAxis.setTickUnit(1);
            return;
        }
        perfChart.setVisible(true);
        perfChart.setManaged(true);
        chartEmpty.setVisible(false);
        chartEmpty.setManaged(false);

        // X values are epoch seconds; Y is portfolio USD value.
        for (PricePoint p : points) {
            series.getData().add(new XYChart.Data<>(
                    p.timestamp().getEpochSecond(), p.portfolioValueUsd().doubleValue()));
        }

        // X axis: date labels with bounds padded slightly past the data.
        xAxis.setTickLabelFormatter(new javafx.util.StringConverter<Number>() {
            private final java.time.format.DateTimeFormatter f =
                    DateTimeFormatter.ofPattern("MMM d", Locale.US);
            @Override public String toString(Number n) {
                return java.time.Instant.ofEpochSecond(n.longValue()).atZone(java.time.ZoneId.systemDefault()).format(f);
            }
            @Override public Number fromString(String s) { return 0; }
        });

        double min = points.get(0).timestamp().getEpochSecond();
        double max = points.get(points.size() - 1).timestamp().getEpochSecond();
        double span = Math.max(1.0, max - min);
        xAxis.setLowerBound(min - span * 0.03);
        xAxis.setUpperBound(max + span * 0.03);
        xAxis.setTickUnit(niceTickSeconds(span));

        // Y axis: currency-ish labels.
        yAxis.setTickLabelFormatter(new javafx.util.StringConverter<Number>() {
            @Override public String toString(Number n) {
                double v = n.doubleValue();
                if (Math.abs(v) >= 1_000_000) return String.format(Locale.US, "$%.1fM", v / 1_000_000);
                if (Math.abs(v) >= 1_000) return String.format(Locale.US, "$%.1fK", v / 1_000);
                return String.format(Locale.US, "$%.0f", v);
            }
            @Override public Number fromString(String s) { return 0; }
        });
    }

    /** ~6 ticks across the span, snapped to a readable unit (seconds). */
    private static double niceTickSeconds(double spanSeconds) {
        long[] units = {
                3600,            // 1h
                6 * 3600,        // 6h
                12 * 3600,       // 12h
                86400,           // 1d
                2L * 86400,      // 2d
                7L * 86400,      // 7d
                14L * 86400,     // 14d
                30L * 86400,     // 30d
                90L * 86400};    // 90d
        double target = spanSeconds / 6.0;
        for (long u : units) if (u >= target) return u;
        return spanSeconds / 6.0;
    }

    // ============================ ACTIONS ================================

    @FXML private void onViewAllTransactions() {
        navigation.navigate(NavigationService.Page.TRANSACTIONS);
    }

    @FXML private void goMarket() { navigation.navigate(NavigationService.Page.MARKET); }
    @FXML private void goTrading() { navigation.navigate(NavigationService.Page.TRADING); }
    @FXML private void goWallets() { navigation.navigate(NavigationService.Page.WALLETS); }
    @FXML private void goWatchlist() { navigation.navigate(NavigationService.Page.WATCHLIST); }

    // ============================ FORMAT =================================

    private static String plural(long n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    private String usd(BigDecimal v) {
        if (v == null) return "—";
        return USD.format(v);
    }

    private String pct(BigDecimal v) {
        if (v == null) return "—";
        return String.format(Locale.US, "%+.2f%%", v);
    }

    private String fmtQty(BigDecimal v) {
        if (v == null) return "—";
        return PLAIN.format(v.stripTrailingZeros());
    }
}
