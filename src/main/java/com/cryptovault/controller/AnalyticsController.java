package com.cryptovault.controller;

import com.cryptovault.model.AllocationSlice;
import com.cryptovault.model.InvestmentGoal;
import com.cryptovault.model.PortfolioAnalytics;
import com.cryptovault.model.PortfolioSnapshot;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.StressScenario;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.InvestmentGoalService;
import com.cryptovault.service.PortfolioAnalyticsCalculator;
import com.cryptovault.service.PortfolioAnalyticsService;
import com.cryptovault.service.impl.InvestmentGoalServiceImpl;
import com.cryptovault.service.impl.PortfolioAnalyticsServiceImpl;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.PieChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/** Portfolio Intelligence page — KPIs, performance, allocation, risk, goals. */
public class AnalyticsController implements Navigable {

    // KPI cards
    @FXML private Label kpiValue, kpiValueSub, kpiInvested, kpiInvestedSub;
    @FXML private Label kpiRealized, kpiRealizedSub, kpiUnrealized, kpiUnrealizedSub;
    @FXML private Label kpiTotal, kpiTotalSub, kpiReturn, kpiReturnSub;
    @FXML private Label kpiFees, kpiFeesSub, kpiBestWorst, kpiBestWorstSub;

    // performance
    @FXML private ToggleGroup periodGroup;
    @FXML private LineChart<Number, Number> perfChart;
    @FXML private Label perfNote;

    // benchmark
    @FXML private Label bmPf, bmBtc, bmDiff, bmWindow, bmNote;
    @FXML private ComboBox<String> benchmarkBox;
    @FXML private Label bmBtcLabel;
    @FXML private Button exportSnapBtn;

    // allocation
    @FXML private ComboBox<String> allocModeBox;
    @FXML private PieChart allocChart;
    @FXML private TableView<AllocationSlice> allocTable;
    @FXML private TableColumn<AllocationSlice, String> colAllocName;
    @FXML private TableColumn<AllocationSlice, String> colAllocPct;
    @FXML private TableColumn<AllocationSlice, String> colAllocValue;
    @FXML private TableColumn<AllocationSlice, String> colAllocQty;
    @FXML private Label allocNote;

    // P/L
    @FXML private Label plUnrealized, plRealized, plFees, plTotal;

    // risk
    @FXML private Label riskConcentration, riskStable, riskCash;
    @FXML private Label riskDiversification, riskVolatility, riskNote;

    // stress test (hypothetical, read-only)
    @FXML private Label stressCurrent, stressCash, stressCrypto, stressNote;
    @FXML private Label stressM10Value, stressM10Loss;
    @FXML private Label stressM30Value, stressM30Loss;
    @FXML private Label stressM50Value, stressM50Loss;

    // goals + snapshots
    @FXML private VBox goalsBox;
    @FXML private Label goalsEmpty;
    @FXML private TableView<PortfolioSnapshot> snapTable;
    @FXML private TableColumn<PortfolioSnapshot, String> colSnapTime;
    @FXML private TableColumn<PortfolioSnapshot, String> colSnapValue;
    @FXML private TableColumn<PortfolioSnapshot, String> colSnapInvested;
    @FXML private TableColumn<PortfolioSnapshot, String> colSnapAssets;
    @FXML private Label snapNote;
    @FXML private ProgressIndicator loading;
    @FXML private ScrollPane scrollPane;
    @FXML private FlowPane kpiRow, midRow, botRow;

    private final PortfolioAnalyticsService analyticsService = new PortfolioAnalyticsServiceImpl();
    private final InvestmentGoalService goalService = new InvestmentGoalServiceImpl();
    private NavigationService navigation;
    private PortfolioAnalytics analytics;
    private com.cryptovault.model.StressTestResult stress;

    private static final NumberFormat USD_FMT = NumberFormat.getCurrencyInstance(Locale.US);
    private static final DateTimeFormatter DT =
            DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US);
    /** Span of the currently rendered chart window — drives axis label format. */
    private long chartSpanMillis = java.time.Duration.ofDays(7).toMillis();
    private static final String[] PALETTE = {
            "#D4AF6A", "#E8C88F", "#5FBF8F", "#E5B04E", "#E5786D",
            "#B08D57", "#7E9471", "#9C968B", "#C9B98A", "#8A7B5C"};

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        setupCharts();
        setupTables();
        allocModeBox.getItems().setAll("Crypto", "Wallet", "Category");
        allocModeBox.getSelectionModel().select("Crypto");
        allocModeBox.valueProperty().addListener((o, a, b) -> renderAllocation());
        periodGroup.selectedToggleProperty().addListener((o, a, b) -> loadPerformance());
        benchmarkBox.getItems().setAll("BTC", "ETH", "S&P 500");
        benchmarkBox.getSelectionModel().select("BTC");
        benchmarkBox.valueProperty().addListener((o, a, b) -> {
            bmBtcLabel.setText(benchmarkKey() + " return");
            loadPerformance();
        });
        bmBtcLabel.setText("BTC return");
        bindWrapLengths();
        loadAll();
    }

    /** Card rows wrap to the real viewport width — no clipping at any size. */
    private void bindWrapLengths() {
        for (FlowPane row : new FlowPane[]{kpiRow, midRow, botRow}) {
            row.prefWrapLengthProperty().bind(Bindings.createDoubleBinding(
                    () -> Math.max(320, scrollPane.getViewportBounds().getWidth() - 8),
                    scrollPane.viewportBoundsProperty()));
        }
    }

    private void setupCharts() {
        perfChart.setCreateSymbols(false);
        perfChart.setAnimated(false);
        perfChart.getData().clear();
        // X axis carries epoch millis internally; labels render as dates.
        if (perfChart.getXAxis() instanceof NumberAxis xAxis) {
            // Manual bounds are set per render — auto-range would override them.
            xAxis.setAutoRanging(false);
            xAxis.setTickLabelFormatter(new StringConverter<Number>() {
                @Override public String toString(Number object) {
                    return formatAxisTime(object.longValue());
                }
                @Override public Number fromString(String string) { return 0; }
            });
        }
    }

    private String formatAxisTime(long epochMilli) {
        LocalDateTime dt = LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(epochMilli), java.time.ZoneId.systemDefault());
        if (chartSpanMillis <= java.time.Duration.ofDays(2).toMillis()) {
            return dt.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US));
        }
        if (chartSpanMillis <= java.time.Duration.ofDays(400).toMillis()) {
            return dt.format(DateTimeFormatter.ofPattern("MMM d", Locale.US));
        }
        return dt.format(DateTimeFormatter.ofPattern("MMM yy", Locale.US));
    }

    private void setupTables() {
        colAllocName.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getLabel()));
        colAllocPct.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getPct() != null ? d.getValue().getPct().toPlainString() + "%" : "—"));
        colAllocValue.setCellValueFactory(d -> new SimpleStringProperty(usd(d.getValue().getValueUsd())));
        colAllocQty.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getQuantity() != null ? qty(d.getValue().getQuantity()) : "—"));
        allocTable.setPlaceholder(new Label("No priced assets."));

        colSnapTime.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getRecordedAt() != null ? d.getValue().getRecordedAt().format(DT) : "—"));
        colSnapValue.setCellValueFactory(d -> new SimpleStringProperty(usd(d.getValue().getTotalValueUsd())));
        colSnapInvested.setCellValueFactory(d -> new SimpleStringProperty(usd(d.getValue().getInvestedUsd())));
        colSnapAssets.setCellValueFactory(d -> new SimpleStringProperty(
                String.valueOf(d.getValue().getAssetCount())));
        snapTable.setPlaceholder(new Label("No snapshots yet — they accumulate as you trade and visit this page."));
        // Columns compress to fit narrow windows instead of clipping.
        allocTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        snapTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
    }

    // ============================ LOAD =====================================

    private void loadAll() {
        loading.setVisible(true);
        loading.setManaged(true);

        Task<Void> bootstrap = new Task<>() {
            @Override protected Void call() {
                analyticsService.ensureRecentSnapshot();
                analytics = analyticsService.getAnalytics();
                stress = analyticsService.stressTest();
                return null;
            }
        };
        bootstrap.setOnSucceeded(e -> {
            renderKpis();
            renderBenchmark();
            renderPl();
            renderRisk();
            renderStress();
            renderAllocation();
            loadPerformance();
            loadSnapshots();
            loadGoals();
            loading.setVisible(false);
            loading.setManaged(false);
        });
        bootstrap.setOnFailed(e -> {
            loading.setVisible(false);
            loading.setManaged(false);
            showAlert("Could not load analytics", String.valueOf(e.getSource().getException()));
        });
        new Thread(bootstrap, "analytics-load").start();
    }

    private void loadPerformance() {
        if (analytics == null) return;
        LocalDateTime to = LocalDateTime.now();
        LocalDateTime from = switch (periodLabel()) {
            case "24H" -> to.minus(1, ChronoUnit.DAYS);
            case "7D" -> to.minus(7, ChronoUnit.DAYS);
            case "30D" -> to.minus(30, ChronoUnit.DAYS);
            case "90D" -> to.minus(90, ChronoUnit.DAYS);
            case "1Y" -> to.minus(365, ChronoUnit.DAYS);
            default -> LocalDateTime.of(2020, 1, 1, 0, 0);
        };
        LocalDateTime f = from;

        // Single background task fetches BOTH series — no cross-task race,
        // no partial renders. UI update happens once on the FX thread.
        Task<ChartData> task = new Task<>() {
            @Override protected ChartData call() {
                return new ChartData(
                        analyticsService.portfolioSeries(f, to),
                        analyticsService.benchmarkSeries(benchmarkKey(), f, to));
            }
        };
        task.setOnSucceeded(e -> {
            ChartData d = task.getValue();
            renderPerformanceChart(d.portfolio, d.btc);
            renderBenchmarkWindow(d, f, to);
        });
        task.setOnFailed(e -> perfNote.setText(
                "Could not load performance data — try again later."));
        new Thread(task, "perf-series").start();
    }

    /**
     * Benchmark card follows the SAME window as the performance chart —
     * returns are first→last point of each series over [from, to], so the
     * comparison is always meaningful for the selected period.
     */
    private void renderBenchmarkWindow(ChartData d, LocalDateTime from,
                                       LocalDateTime to) {
        List<PricePoint> pf = d.portfolio;
        List<PricePoint> btc = d.btc;
        boolean ok = pf.size() >= 2 && btc.size() >= 2;
        if (ok) {
            BigDecimal pfRet = PortfolioAnalyticsCalculator.periodReturnPct(
                    pf.get(0).portfolioValueUsd(),
                    pf.get(pf.size() - 1).portfolioValueUsd());
            BigDecimal btcRet = PortfolioAnalyticsCalculator.periodReturnPct(
                    btc.get(0).portfolioValueUsd(),
                    btc.get(btc.size() - 1).portfolioValueUsd());
            bmPf.setText(pct(pfRet));
            bmBtc.setText(pct(btcRet));
            bmDiff.setText(pfRet != null && btcRet != null
                    ? (pfRet.subtract(btcRet).signum() >= 0 ? "+" : "")
                            + pfRet.subtract(btcRet).setScale(2,
                                    java.math.RoundingMode.HALF_UP).toPlainString() + " pts"
                    : "N/A");
            bmWindow.setText(from.format(DateTimeFormatter.ofPattern("MMM d", Locale.US)) + " → "
                    + to.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)));
            bmNote.setText("Portfolio vs " + ("SP500".equals(benchmarkKey())
                            ? "S&P 500 (simulated)" : benchmarkKey())
                    + " over the selected window (" + periodLabel()
                    + ") — same start/end for both series.");
        } else {
            bmPf.setText("N/A"); bmBtc.setText("N/A"); bmDiff.setText("N/A");
            bmWindow.setText(periodLabel() + " window");
            bmNote.setText("Not enough snapshot/BTC history in this window — "
                    + "try a longer period or ALL.");
        }
    }

    /** Benchmark selector → series key ("S&P 500" maps to the simulated SP500). */
    private String benchmarkKey() {
        String v = benchmarkBox != null ? benchmarkBox.getValue() : null;
        if (v == null) return "BTC";
        return v.startsWith("S&P") ? "SP500" : v;
    }

    private String periodLabel() {
        ToggleButton sel = (ToggleButton) periodGroup.getSelectedToggle();
        return sel != null ? sel.getText() : "7D";
    }

    // ============================ RENDER ==================================

    private void renderKpis() {
        PortfolioAnalytics a = analytics;
        kpiValue.setText(usd(a.getPortfolioValueUsd()));
        kpiValueSub.setText(priceStatusText(a));
        kpiInvested.setText(usd(a.getTotalInvestedUsd()));
        kpiInvestedSub.setText("acquisition cost basis");

        setPl(kpiRealized, a.getRealizedPlUsd());
        kpiRealizedSub.setText("closed trades");
        setPl(kpiUnrealized, a.getUnrealizedPlUsd());
        kpiUnrealizedSub.setText("open positions");
        setPl(kpiTotal, a.getTotalPlUsd());
        kpiTotalSub.setText("realized + unrealized");

        kpiReturn.setText(a.getReturnPct() != null ? a.getReturnPct().toPlainString() + "%" : "N/A");
        kpiReturnSub.setText("Total P/L ÷ invested cost basis × 100 (fees included)");

        kpiFees.setText(usd(a.getTotalFeesUsd()));
        kpiFeesSub.setText("simulated trading fees");

        if (a.getBestAsset() != null && a.getWorstAsset() != null) {
            kpiBestWorst.setText(a.getBestAsset().getSymbol() + " / " + a.getWorstAsset().getSymbol());
            kpiBestWorstSub.setText("best " + pct(a.getBestAsset().getUnrealizedPlPct())
                    + " · worst " + pct(a.getWorstAsset().getUnrealizedPlPct()));
        } else {
            kpiBestWorst.setText("N/A");
            kpiBestWorstSub.setText("no priced crypto holdings");
        }
    }

    private void setPl(Label value, BigDecimal pl) {
        if (pl == null) { value.setText("N/A"); value.setStyle(""); }
        else {
            value.setText(usd(pl));
            value.setStyle("-fx-text-fill:" + (pl.signum() >= 0 ? "#5FBF8F" : "#E5786D") + ";");
        }
        value.setFont(javafx.scene.text.Font.font("Manrope",
                javafx.scene.text.FontWeight.BOLD, 20));
    }

    private void renderBenchmark() {
        PortfolioAnalytics a = analytics;
        if (a.isBenchmarkAvailable()) {
            bmPf.setText(pct(a.getPortfolioReturnPct()));
            bmBtc.setText(pct(a.getBtcReturnPct()));
            bmDiff.setText(a.getBenchmarkDiffPct() != null
                    ? (a.getBenchmarkDiffPct().signum() >= 0 ? "+" : "")
                            + a.getBenchmarkDiffPct().toPlainString() + " pts" : "N/A");
            bmWindow.setText(a.getBenchmarkFrom() != null && a.getBenchmarkTo() != null
                    ? a.getBenchmarkFrom().format(DateTimeFormatter.ofPattern("MMM d", Locale.US)) + " → "
                            + a.getBenchmarkTo().format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
                    : "—");
            bmNote.setText("Same start/end window for both series. Snapshot history began when "
                    + "analytics was enabled — earlier periods show insufficient data.");
        } else {
            bmPf.setText("N/A"); bmBtc.setText("N/A"); bmDiff.setText("N/A"); bmWindow.setText("—");
            bmNote.setText("Benchmark unavailable — needs at least 2 portfolio snapshots and BTC "
                    + "price history over the same window. Snapshots accumulate as you use the app.");
        }
    }

    private void renderPl() {
        PortfolioAnalytics a = analytics;
        plUnrealized.setText(usd(a.getUnrealizedPlUsd()));
        plRealized.setText(usd(a.getRealizedPlUsd()));
        plFees.setText(usd(a.getTotalFeesUsd()));
        plTotal.setText(usd(a.getTotalPlUsd()));
        plTotal.setStyle("-fx-text-fill:" + (a.getTotalPlUsd() != null && a.getTotalPlUsd().signum() >= 0
                ? "#5FBF8F" : "#E5786D") + ";");
    }

    private void renderRisk() {
        PortfolioAnalytics a = analytics;
        riskConcentration.setText(a.getConcentrationPct() != null
                ? a.getConcentrationPct().toPlainString() + "%" : "N/A");
        riskStable.setText(a.getStablecoinPct() != null
                ? a.getStablecoinPct().toPlainString() + "%" : "N/A");
        riskCash.setText(a.getCashPct() != null
                ? a.getCashPct().toPlainString() + "%" : "N/A");
        riskDiversification.setText(a.getDiversificationScore() != null
                ? a.getDiversificationScore().toPlainString() + " / 100" : "N/A");
        riskVolatility.setText(a.getAvgVolatilityPct() != null
                ? "±" + a.getAvgVolatilityPct().toPlainString() + "%"
                        + " (" + a.getVolatilityAssetCount()
                        + (a.getVolatilityAssetCount() == 1 ? " asset" : " assets") + ")" : "N/A");
        riskNote.setText("Diversification = normalized Herfindahl index inverse (100 = perfectly "
                + "balanced). Volatility = stdev of period returns over 30d price history; N/A when "
                + "history is insufficient. Indicators describe past data only — no price prediction.");
    }

    private void renderStress() {
        if (stress == null) return;
        stressCurrent.setText(usd(stress.currentValueUsd()));
        stressCash.setText(usd(stress.cashValueUsd()));
        stressCrypto.setText(usd(stress.cryptoValueUsd()));
        List<StressScenario> s = stress.scenarios();
        if (s.size() == 3) {
            setStressRow(s.get(0), stressM10Value, stressM10Loss);
            setStressRow(s.get(1), stressM30Value, stressM30Loss);
            setStressRow(s.get(2), stressM50Value, stressM50Loss);
        }
        stressNote.setText("Hypothetical scenario only — applies a uniform drop to all "
                + "crypto holdings at current prices. USD cash is unchanged. "
                + "No trades, snapshots or notifications are created.");
    }

    private void setStressRow(StressScenario s, Label value, Label loss) {
        value.setText(usd(s.scenarioValueUsd()));
        loss.setText("−" + usd(s.estimatedLossUsd().abs()));
        loss.setStyle("-fx-text-fill:#E5786D;");
    }

    private void renderAllocation() {
        if (analytics == null) return;
        List<AllocationSlice> slices = switch (allocModeBox.getValue()) {
            case "Wallet" -> analytics.getByWallet();
            case "Category" -> analytics.getByCategory();
            default -> analytics.getByCrypto();
        };

        allocChart.getData().clear();
        int i = 0;
        for (AllocationSlice s : slices) {
            PieChart.Data d = new PieChart.Data(s.getLabel(),
                    s.getPct() != null ? s.getPct().doubleValue() : 0);
            String color = PALETTE[i++ % PALETTE.length];
            // The slice node is created lazily by the chart — style it once
            // it materializes instead of calling getNode() immediately.
            d.nodeProperty().addListener((obs, oldNode, node) -> {
                if (node != null) node.setStyle("-fx-pie-color: " + color + ";");
            });
            allocChart.getData().add(d);
        }
        allocTable.getItems().setAll(slices);

        BigDecimal excluded = analytics.getUnpricedValueUsd();
        allocNote.setText(switch (priceStatus(analytics)) {
            case ALL -> "All held assets priced live. Percentages use current market value; "
                    + "USD cash counts as Cash, not a crypto investment.";
            case SOME -> "⚠ " + analytics.getUnpricedAssetCount()
                    + (analytics.getUnpricedAssetCount() == 1 ? " asset has" : " assets have")
                    + " no market "
                    + "price — valued at cost basis " + usd(excluded)
                    + " and excluded from percentages.";
            case NONE -> "⚠ No market prices available — all holdings valued at cost basis; "
                    + "percentages cannot be computed. Try again when the market feed recovers.";
        });
    }

    private record ChartData(List<PricePoint> portfolio, List<PricePoint> btc) { }

    private void renderPerformanceChart(List<PricePoint> pf, List<PricePoint> btc) {
        perfChart.getData().clear();
        if (pf == null || pf.size() < 2) {
            perfNote.setText("Insufficient snapshot history for this period — snapshots are "
                    + "recorded on trades and analytics visits. Try a longer window or ALL.");
            perfChart.setVisible(false);
            perfChart.setManaged(false);
            if (perfChart.getXAxis() instanceof NumberAxis xAxis) {
                xAxis.setLowerBound(0);
                xAxis.setUpperBound(1);
                xAxis.setTickUnit(1);
            }
            return;
        }
        perfChart.setVisible(true);
        perfChart.setManaged(true);
        // Frame the X axis on the actual data window — epoch-millis values
        // get human-readable date labels via the formatter set in setupCharts.
        long min = pf.stream().mapToLong(p -> p.timestamp().toEpochMilli()).min().orElse(0);
        long max = pf.stream().mapToLong(p -> p.timestamp().toEpochMilli()).max().orElse(1);
        if (btc.size() >= 2) {
            min = Math.min(min, btc.stream().mapToLong(p -> p.timestamp().toEpochMilli()).min().orElse(min));
            max = Math.max(max, btc.stream().mapToLong(p -> p.timestamp().toEpochMilli()).max().orElse(max));
        }
        long span = Math.max(1, max - min);
        chartSpanMillis = span;
        if (perfChart.getXAxis() instanceof NumberAxis xAxis) {
            long pad = Math.max(span / 20, java.time.Duration.ofHours(1).toMillis());
            xAxis.setLowerBound(min - pad);
            xAxis.setUpperBound(max + pad);
            xAxis.setTickUnit(pickTickUnit(span));
        }
        // Normalize both series to first point = 100 for comparability.
        XYChart.Series<Number, Number> pfSeries = new XYChart.Series<>();
        pfSeries.setName("Portfolio");
        BigDecimal base = pf.get(0).portfolioValueUsd();
        for (PricePoint p : pf) {
            double norm = base.signum() > 0
                    ? p.portfolioValueUsd().doubleValue() / base.doubleValue() * 100 : 0;
            pfSeries.getData().add(new XYChart.Data<>(
                    p.timestamp().toEpochMilli(), norm));
        }
        pfSeries.nodeProperty().addListener((o, a, n) -> {
            if (n != null) n.setStyle("-fx-stroke: #D4AF6A;");
        });
        perfChart.getData().add(pfSeries);

        if (btc.size() >= 2) {
            XYChart.Series<Number, Number> btcSeries = new XYChart.Series<>();
            btcSeries.setName("S&P500".equals(benchmarkKey()) ? "S&P 500 (sim.)" : benchmarkKey());
            BigDecimal bbase = btc.get(0).portfolioValueUsd();
            for (PricePoint p : btc) {
                double norm = bbase.signum() > 0
                        ? p.portfolioValueUsd().doubleValue() / bbase.doubleValue() * 100 : 0;
                btcSeries.getData().add(new XYChart.Data<>(
                        p.timestamp().toEpochMilli(), norm));
            }
            btcSeries.nodeProperty().addListener((o, a, n) -> {
                if (n != null) n.setStyle("-fx-stroke: #E8C88F;");
            });
            perfChart.getData().add(btcSeries);
        }
        perfNote.setText(pf.size() + " snapshot" + (pf.size() == 1 ? "" : "s")
                + " in window · normalized to 100 at window start");
    }

    /** ~8 readable ticks across the window, snapped to sensible units. */
    private static double pickTickUnit(long spanMillis) {
        long[] units = {
                java.time.Duration.ofHours(1).toMillis(),
                java.time.Duration.ofHours(3).toMillis(),
                java.time.Duration.ofHours(6).toMillis(),
                java.time.Duration.ofHours(12).toMillis(),
                java.time.Duration.ofDays(1).toMillis(),
                java.time.Duration.ofDays(2).toMillis(),
                java.time.Duration.ofDays(7).toMillis(),
                java.time.Duration.ofDays(14).toMillis(),
                java.time.Duration.ofDays(30).toMillis(),
                java.time.Duration.ofDays(90).toMillis()};
        long target = Math.max(1, spanMillis / 8);
        for (long u : units) if (u >= target) return u;
        return spanMillis / 6.0;
    }

    /** Export snapshot history to CSV. */
    @FXML
    private void onExportSnapshots() {
        javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle("Export snapshot history");
        fc.setInitialFileName("cryptovault-snapshots-" + java.time.LocalDate.now() + ".csv");
        fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(
                "CSV files", "*.csv"));
        java.io.File file = fc.showSaveDialog(scrollPane.getScene().getWindow());
        if (file == null) return;
        try (java.io.PrintWriter w = new java.io.PrintWriter(
                new java.io.OutputStreamWriter(new java.io.FileOutputStream(file),
                        java.nio.charset.StandardCharsets.UTF_8))) {
            w.println("recorded_at,total_value_usd,invested_usd,asset_count");
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US);
            for (PortfolioSnapshot s : snapTable.getItems()) {
                w.println((s.getRecordedAt() != null ? s.getRecordedAt().format(fmt) : "") + ","
                        + s.getTotalValueUsd() + "," + s.getInvestedUsd() + ","
                        + s.getAssetCount());
            }
        } catch (java.io.IOException ex) {
            showAlert("Export failed", "Could not write CSV: " + ex.getMessage());
        }
    }

    private void loadSnapshots() {
        Task<List<PortfolioSnapshot>> task = new Task<>() {
            @Override protected List<PortfolioSnapshot> call() {
                return analyticsService.snapshotHistory();
            }
        };
        task.setOnSucceeded(e -> snapTable.getItems().setAll(task.getValue()));
        new Thread(task, "snap-load").start();
    }

    private void loadGoals() {
        Task<List<InvestmentGoal>> task = new Task<>() {
            @Override protected List<InvestmentGoal> call() {
                return goalService.listGoals();
            }
        };
        task.setOnSucceeded(e -> renderGoals(task.getValue()));
        task.setOnFailed(e -> showAlert("Goals unavailable", "Could not load investment goals."));
        new Thread(task, "goals-load").start();
    }

    private void renderGoals(List<InvestmentGoal> goals) {
        goalsBox.getChildren().clear();
        goalsEmpty.setVisible(goals.isEmpty());
        goalsEmpty.setManaged(goals.isEmpty());
        int i = 0;
        for (InvestmentGoal g : goals) {
            goalsBox.getChildren().add(goalCard(g, PALETTE[i++ % PALETTE.length]));
        }
    }

    private Region goalCard(InvestmentGoal g, String color) {
        VBox card = new VBox(8);
        card.getStyleClass().add("card");
        card.setPadding(new javafx.geometry.Insets(14, 16, 14, 16));

        HBox head = new HBox(10);
        head.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label name = new Label(g.getName());
        name.setFont(javafx.scene.text.Font.font("Manrope",
                javafx.scene.text.FontWeight.BOLD, 14));
        name.setStyle("-fx-text-fill:#F4EFE6;");
        head.getChildren().add(name);
        if (g.isAchieved()) {
            Label badge = new Label("REACHED");
            badge.getStyleClass().add("badge");
            badge.getStyleClass().add("badge-success");
            head.getChildren().add(badge);
        }
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button edit = new Button("Edit");
        edit.getStyleClass().add("btn-secondary");
        edit.setOnAction(e -> goalDialog(g));
        Button del = new Button("Delete");
        del.getStyleClass().add("btn-secondary");
        del.setOnAction(e -> {
            Alert confirm = com.cryptovault.utils.DarkDialogs.alert(Alert.AlertType.CONFIRMATION);
            confirm.setTitle("Delete goal");
            confirm.setHeaderText(null);
            confirm.setContentText("Delete goal '" + g.getName() + "'?");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
                Task<Void> t = new Task<>() {
                    @Override protected Void call() {
                        goalService.deleteGoal(g.getId());
                        return null;
                    }
                };
                t.setOnSucceeded(ev -> loadGoals());
                new Thread(t, "goal-del").start();
            }
        });
        head.getChildren().addAll(spacer, edit, del);

        ProgressBar bar = new ProgressBar();
        double pct = g.getProgressPct() != null
                ? g.getProgressPct().min(BigDecimal.valueOf(100)).doubleValue() / 100 : 0;
        bar.setProgress(Math.min(1.0, pct));
        bar.setPrefHeight(8);
        bar.setStyle("-fx-accent: " + color + ";");

        Label detail = new Label(usd(g.getCurrentValueUsd()) + " of "
                + usd(g.getTargetAmountUsd())
                + (g.getProgressPct() != null ? "  ·  " + g.getProgressPct().toPlainString() + "%" : "")
                + (g.getTargetDate() != null ? "  ·  by " + g.getTargetDate() : ""));
        detail.getStyleClass().add("page-subtitle");

        card.getChildren().addAll(head, bar, detail);
        return card;
    }

    @FXML private void onNewGoal() { goalDialog(null); }

    private void goalDialog(InvestmentGoal existing) {
        Dialog<InvestmentGoal> dlg = new Dialog<>();
        dlg.setTitle(existing != null ? "Edit goal" : "New investment goal");
        dlg.setHeaderText("Set a USD portfolio target — a goal is a target, not a guarantee.");

        TextField nameField = new TextField(existing != null ? existing.getName() : "");
        nameField.setPromptText("e.g. Retirement fund");
        TextField targetField = new TextField(existing != null
                ? existing.getTargetAmountUsd().stripTrailingZeros().toPlainString() : "");
        targetField.setPromptText("50000");
        DatePicker datePicker = new DatePicker(existing != null ? existing.getTargetDate() : null);

        GridPane grid = new GridPane();
        grid.setHgap(10); grid.setVgap(10);
        grid.add(new Label("Name"), 0, 0);
        grid.add(nameField, 1, 0);
        grid.add(new Label("Target (USD)"), 0, 1);
        grid.add(targetField, 1, 1);
        grid.add(new Label("Target date (optional)"), 0, 2);
        grid.add(datePicker, 1, 2);
        dlg.getDialogPane().setContent(grid);
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        dlg.setResultConverter(btn -> {
            if (btn != ButtonType.OK) return null;
            InvestmentGoal g = new InvestmentGoal();
            g.setName(nameField.getText());
            try {
                g.setTargetAmountUsd(new BigDecimal(targetField.getText().trim()));
            } catch (Exception e) {
                showAlert("Invalid target", "Enter a positive USD amount.");
                return null;
            }
            g.setTargetDate(datePicker.getValue());
            return g;
        });

        dlg.showAndWait().ifPresent(g -> {
            Task<Void> t = new Task<>() {
                @Override protected Void call() {
                    if (existing != null) {
                        goalService.updateGoal(existing.getId(), g.getName(),
                                g.getTargetAmountUsd(), g.getTargetDate());
                    } else {
                        goalService.createGoal(g.getName(), g.getTargetAmountUsd(), g.getTargetDate());
                    }
                    return null;
                }
            };
            t.setOnFailed(e -> showAlert("Save failed",
                    String.valueOf(e.getSource().getException())));
            t.setOnSucceeded(e -> loadGoals());
            new Thread(t, "goal-save").start();
        });
    }

    // ============================ UTILS ====================================

    private enum PriceStatus { ALL, SOME, NONE }

    private static PriceStatus priceStatus(PortfolioAnalytics a) {
        if (a.getUnpricedAssetCount() == 0 && a.getPricedAssetCount() > 0) return PriceStatus.ALL;
        if (a.getPricedAssetCount() == 0 && a.getUnpricedAssetCount() > 0) return PriceStatus.NONE;
        if (a.getPricedAssetCount() == 0 && a.getUnpricedAssetCount() == 0) return PriceStatus.NONE;
        return PriceStatus.SOME;
    }

    private static String priceStatusText(PortfolioAnalytics a) {
        return switch (priceStatus(a)) {
            case ALL -> "all prices live";
            case SOME -> "⚠ " + a.getUnpricedAssetCount()
                    + (a.getUnpricedAssetCount() == 1 ? " asset" : " assets")
                    + " unpriced — valued at cost";
            case NONE -> "⚠ no market prices — all holdings at cost";
        };
    }

    private static String usd(BigDecimal v) {
        return v == null ? "N/A" : USD_FMT.format(v.setScale(2, RoundingMode.HALF_UP));
    }

    private static String qty(BigDecimal v) {
        return v == null ? "—" : new java.text.DecimalFormat("#,##0.########",
                java.text.DecimalFormatSymbols.getInstance(Locale.US)).format(v.stripTrailingZeros());
    }

    private static String pct(BigDecimal v) {
        return v == null ? "N/A" : (v.signum() >= 0 ? "+" : "") + v.toPlainString() + "%";
    }

    private void showAlert(String title, String msg) {
        Alert a = com.cryptovault.utils.DarkDialogs.alert(Alert.AlertType.WARNING);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }
}
