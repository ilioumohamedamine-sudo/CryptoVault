package com.cryptovault.controller;

import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.TradeOrder;
import com.cryptovault.model.TradeQuote;
import com.cryptovault.model.TradeResult;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.WalletSummary;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.PriceChangedException;
import com.cryptovault.service.QuoteExpiredException;
import com.cryptovault.service.TradingService;
import com.cryptovault.service.WalletService;
import com.cryptovault.service.impl.MarketServiceImpl;
import com.cryptovault.service.impl.TradingServiceImpl;
import com.cryptovault.service.impl.WalletServiceImpl;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Trading workspace: BUY / SELL / SWAP with live quotes and confirmation. */
public class TradingController implements Navigable {

    // ---- controls ----
    @FXML private ToggleButton tabBuy;
    @FXML private ToggleButton tabSell;
    @FXML private ToggleButton tabSwap;
    @FXML private ToggleGroup typeGroup;
    @FXML private ComboBox<WalletSummary> walletBox;
    @FXML private VBox buyFields;
    @FXML private ComboBox<Cryptocurrency> buyCoinBox;
    @FXML private TextField buyAmountField;
    @FXML private ComboBox<String> buyModeBox;
    @FXML private VBox sellFields;
    @FXML private ComboBox<Cryptocurrency> sellCoinBox;
    @FXML private TextField sellAmountField;
    @FXML private VBox swapFields;
    @FXML private ComboBox<Cryptocurrency> swapFromBox;
    @FXML private ComboBox<Cryptocurrency> swapToBox;
    @FXML private TextField swapAmountField;
    @FXML private Label balanceLabel;
    @FXML private Label priceLabel;
    @FXML private Button quoteBtn;

    // ---- quote ----
    @FXML private VBox quotePanel;
    @FXML private Label quoteExpiry;
    @FXML private Label qPay;
    @FXML private Label qReceive;
    @FXML private Label qPrice;
    @FXML private Label qGross;
    @FXML private Label qFee;
    @FXML private Label qNet;
    @FXML private Label qPlRow;
    @FXML private Label qPl;
    @FXML private Button confirmBtn;

    // ---- trades ----
    @FXML private TableView<Transaction> tradesTable;
    @FXML private TableColumn<Transaction, String> colType;
    @FXML private TableColumn<Transaction, String> colPair;
    @FXML private TableColumn<Transaction, String> colQty;
    @FXML private TableColumn<Transaction, String> colExec;
    @FXML private TableColumn<Transaction, String> colGross;
    @FXML private TableColumn<Transaction, String> colFee;
    @FXML private TableColumn<Transaction, String> colNet;
    @FXML private TableColumn<Transaction, String> colDate;
    @FXML private TableColumn<Transaction, String> colRef;
    @FXML private Label tradesEmpty;

    private final TradingService tradingService = new TradingServiceImpl();
    private final WalletService walletService = new WalletServiceImpl();
    private final MarketService marketService = new MarketServiceImpl();
    private NavigationService navigation;

    private TradeQuote currentQuote;
    private Timeline expiryTimeline;

    private static final NumberFormat USD_FMT = NumberFormat.getCurrencyInstance(Locale.US);
    private static final NumberFormat QTY_FMT = new java.text.DecimalFormat("#,##0.########",
            java.text.DecimalFormatSymbols.getInstance(Locale.US));
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("MMM d, HH:mm:ss", Locale.US);

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        setupTables();
        setupTabs();
        buyModeBox.getItems().setAll("USD", "Coin");
        buyModeBox.getSelectionModel().select("USD");
        walletBox.setConverter(new StringConverter<>() {
            @Override public String toString(WalletSummary s) {
                return s == null ? "" : s.getWallet().getName()
                        + (s.getWallet().isDefault() ? " ★" : "");
            }
            @Override public WalletSummary fromString(String s) { return null; }
        });
        CryptocurrencyConverter coinConv = new CryptocurrencyConverter();
        buyCoinBox.setConverter(coinConv);
        sellCoinBox.setConverter(coinConv);
        swapFromBox.setConverter(coinConv);
        swapToBox.setConverter(coinConv);

        loadStaticData();
        loadTrades();
    }

    private static class CryptocurrencyConverter extends StringConverter<Cryptocurrency> {
        @Override public String toString(Cryptocurrency c) {
            return c == null ? "" : c.getSymbol() + " — " + c.getName();
        }
        @Override public Cryptocurrency fromString(String s) { return null; }
    }

    // ============================ SETUP ===================================

    private void setupTabs() {
        Runnable refresh = () -> {
            boolean buy = tabBuy.isSelected();
            boolean sell = tabSell.isSelected();
            buyFields.setVisible(buy); buyFields.setManaged(buy);
            sellFields.setVisible(sell); sellFields.setManaged(sell);
            swapFields.setVisible(!buy && !sell); swapFields.setManaged(!buy && !sell);
            clearQuote();
            refreshPriceInfo();
        };
        typeGroup.selectedToggleProperty().addListener((o, a, b) -> refresh.run());
        walletBox.valueProperty().addListener((o, a, b) -> {
            WalletSummary w = walletBox.getValue();
            walletBox.setTooltip(w == null ? null
                    : new javafx.scene.control.Tooltip(w.getWallet().getName()));
            refreshPriceInfo();
        });
        buyCoinBox.valueProperty().addListener((o, a, b) -> refreshPriceInfo());
        sellCoinBox.valueProperty().addListener((o, a, b) -> refreshPriceInfo());
        swapFromBox.valueProperty().addListener((o, a, b) -> refreshPriceInfo());
        swapToBox.valueProperty().addListener((o, a, b) -> refreshPriceInfo());
        buyAmountField.textProperty().addListener((o, a, b) -> refreshPriceInfo());
        sellAmountField.textProperty().addListener((o, a, b) -> refreshPriceInfo());
        swapAmountField.textProperty().addListener((o, a, b) -> refreshPriceInfo());
    }

    private void setupTables() {
        colType.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getType()));
        colType.setCellFactory(c -> badgeCell());
        colPair.setCellValueFactory(d -> new SimpleStringProperty(pairLabel(d.getValue())));
        colQty.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getQuantity() != null
                        ? QTY_FMT.format(d.getValue().getQuantity()) : "—"));
        colExec.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getPricePerUnit() != null
                        ? usd(d.getValue().getPricePerUnit()) : "—"));
        colGross.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getTotalAmount() != null ? usd(d.getValue().getTotalAmount()) : "—"));
        colFee.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getFeeAmount() != null && d.getValue().getFeeAmount().signum() > 0
                        ? usd(d.getValue().getFeeAmount()) : "—"));
        colNet.setCellValueFactory(d -> new SimpleStringProperty(netLabel(d.getValue())));
        colDate.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getCreatedAt() != null ? d.getValue().getCreatedAt().format(DATE_FMT) : "—"));
        colRef.setCellValueFactory(d -> new SimpleStringProperty(
                shortRef(d.getValue())));
        tradesTable.setPlaceholder(new Label("No trades yet."));
        // Unconstrained: columns keep readable widths and the table scrolls
        // horizontally on narrow windows instead of clipping type badges
        // ("SWAP BUY"/"SWAP SELL") and truncating headers.
        tradesTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
    }

    private TableCell<Transaction, String> badgeCell() {
        return new TableCell<>() {
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) { setText(null); setGraphic(null); return; }
                Label l = new Label(item.replace('_', ' '));
                l.getStyleClass().add("badge");
                l.getStyleClass().add(switch (item) {
                    case "SELL", "SWAP_SELL" -> "badge-danger";
                    case "SWAP_BUY" -> "badge-info";
                    default -> "badge-success";
                });
                setGraphic(l);
            }
        };
    }

    private String pairLabel(Transaction t) {
        String sym = t.getCryptoSymbol() != null ? t.getCryptoSymbol() : "?";
        if ("SWAP_BUY".equals(t.getType()) || "SWAP_SELL".equals(t.getType())) {
            return sym + (t.getCounterCryptoId() != null ? " ⇄ swap" : "");
        }
        return sym;
    }

    private String netLabel(Transaction t) {
        if (t.getTotalAmount() == null) return "—";
        BigDecimal fee = t.getFeeAmount() != null ? t.getFeeAmount() : BigDecimal.ZERO;
        BigDecimal net = "SELL".equals(t.getType()) || "SWAP_SELL".equals(t.getType())
                ? t.getTotalAmount().subtract(fee)
                : t.getTotalAmount().add(fee);
        return usd(net.setScale(2, RoundingMode.HALF_UP));
    }

    private String shortRef(Transaction t) {
        String u = t.getTransactionUuid();
        return u != null && u.length() >= 8 ? u.substring(0, 8) : (u != null ? u : "—");
    }

    // ============================ DATA ====================================

    private void loadStaticData() {
        javafx.concurrent.Task<Void> task = new javafx.concurrent.Task<>() {
            @Override protected Void call() {
                List<WalletSummary> wallets = walletService.listWallets();
                List<Cryptocurrency> coins = tradingService.tradableCoins();
                Platform.runLater(() -> {
                    walletBox.getItems().setAll(wallets);
                    if (!wallets.isEmpty()) walletBox.getSelectionModel().selectFirst();
                    buyCoinBox.getItems().setAll(coins);
                    sellCoinBox.getItems().setAll(coins);
                    swapFromBox.getItems().setAll(coins);
                    swapToBox.getItems().setAll(coins);
                    if (!coins.isEmpty()) {
                        buyCoinBox.getSelectionModel().selectFirst();
                        sellCoinBox.getSelectionModel().selectFirst();
                        swapFromBox.getSelectionModel().selectFirst();
                        swapToBox.getSelectionModel().select(coins.get(coins.size() > 1 ? 1 : 0));
                    }
                    // Deep link from market/watchlist: preselect the coin.
                    String pendingTrade = navigation != null
                            ? navigation.consumePendingTrade() : null;
                    if (pendingTrade != null && !pendingTrade.isBlank() && !coins.isEmpty()) {
                        Cryptocurrency match = coins.stream()
                                .filter(c -> pendingTrade.equalsIgnoreCase(c.getSymbol())
                                        || pendingTrade.equalsIgnoreCase(
                                                c.getGeckoId() != null ? c.getGeckoId() : ""))
                                .findFirst().orElse(null);
                        if (match != null) {
                            buyCoinBox.getSelectionModel().select(match);
                            sellCoinBox.getSelectionModel().select(match);
                            swapFromBox.getSelectionModel().select(match);
                            Cryptocurrency other = coins.stream()
                                    .filter(c -> c.getId() != match.getId()).findFirst()
                                    .orElse(match);
                            swapToBox.getSelectionModel().select(other);
                        }
                    }
                    // Dev hooks (require -Dcryptovault.dev=true):
                    //   -Dcryptovault.tab=buy|sell|swap, -Dcryptovault.quote=1
                    if (com.cryptovault.utils.DevMode.isEnabled()) {
                        String tab = System.getProperty("cryptovault.tab", "buy");
                        if ("sell".equalsIgnoreCase(tab)) tabSell.setSelected(true);
                        else if ("swap".equalsIgnoreCase(tab)) tabSwap.setSelected(true);
                        else tabBuy.setSelected(true);
                        if (System.getProperty("cryptovault.quote") != null) {
                            // Demo amounts so the quote panel renders for screenshots.
                            if (tabBuy.isSelected()) buyAmountField.setText("500");
                            else if (tabSell.isSelected()) sellAmountField.setText("0.05");
                            else swapAmountField.setText("0.05");
                            javafx.application.Platform.runLater(() -> onGetQuote());
                        }
                    }
                    refreshPriceInfo();
                });
                return null;
            }
        };
        new Thread(task, "trading-init").start();
    }

    private void loadTrades() {
        javafx.concurrent.Task<List<Transaction>> task = new javafx.concurrent.Task<>() {
            @Override protected List<Transaction> call() {
                return tradingService.recentTrades(50);
            }
        };
        task.setOnSucceeded(e -> {
            List<Transaction> rows = task.getValue();
            tradesTable.getItems().setAll(rows);
            tradesEmpty.setVisible(rows.isEmpty());
            tradesEmpty.setManaged(rows.isEmpty());
        });
        new Thread(task, "trades-load").start();
    }

    // ============================ PRICE INFO ===============================

    private void refreshPriceInfo() {
        WalletSummary w = walletBox.getValue();
        if (w == null) { balanceLabel.setText(""); priceLabel.setText(""); return; }
        long walletId = w.getWallet().getId();

        // Snapshot UI state — controls must not be touched off the FX thread.
        final boolean isBuy = tabBuy.isSelected();
        final boolean isSell = tabSell.isSelected();
        final String coinSymbol;
        if (isBuy && buyCoinBox.getValue() != null) {
            coinSymbol = buyCoinBox.getValue().getSymbol();
        } else if (isSell && sellCoinBox.getValue() != null) {
            coinSymbol = sellCoinBox.getValue().getSymbol();
        } else if (swapFromBox.getValue() != null) {
            coinSymbol = swapFromBox.getValue().getSymbol();
        } else {
            coinSymbol = null;
        }
        final String swapToSymbol = swapToBox.getValue() != null
                ? swapToBox.getValue().getSymbol() : null;

        javafx.concurrent.Task<String[]> task = new javafx.concurrent.Task<>() {
            @Override protected String[] call() {
                String bal;
                String prc;
                try {
                    if (isBuy) {
                        BigDecimal cash = tradingService.cashBalance(walletId);
                        bal = "Available: " + usd(cash) + " USD";
                        if (coinSymbol != null) {
                            Map<String, CoinPrice> p = marketPrices(coinSymbol);
                            CoinPrice cp = p.get(coinSymbol.toUpperCase());
                            prc = cp != null ? "Price: " + usd(cp.priceUsd()) + " / " + coinSymbol
                                    + (cp.change24hPct() != null ? "  (24h " + cp.change24hPct().setScale(2, RoundingMode.HALF_UP) + "%)" : "")
                                    : "Price unavailable for " + coinSymbol;
                        } else prc = "";
                    } else if (isSell) {
                        AssetHolding h = holdingOf(walletId, coinSymbol);
                        bal = coinSymbol != null
                                ? "Available: " + (h != null ? QTY_FMT.format(h.getQuantity()) : "0") + " " + coinSymbol
                                : "";
                        prc = priceText(coinSymbol);
                    } else {
                        AssetHolding h = holdingOf(walletId, coinSymbol);
                        bal = coinSymbol != null
                                ? "Available: " + (h != null ? QTY_FMT.format(h.getQuantity()) : "0") + " " + coinSymbol
                                : "";
                        prc = priceText(coinSymbol)
                                + (swapToSymbol != null ? "   →   " + priceText(swapToSymbol) : "");
                    }
                } catch (Exception e) {
                    bal = "Balance unavailable"; prc = "";
                }
                return new String[]{bal, prc};
            }
        };
        task.setOnSucceeded(e -> {
            String[] r = task.getValue();
            balanceLabel.setText(r[0]);
            priceLabel.setText(r[1]);
        });
        new Thread(task, "price-info").start();
    }

    private Map<String, CoinPrice> marketPrices(String... symbols) {
        try {
            return marketService.getPrices(List.of(symbols));
        } catch (Exception e) {
            return Map.of();
        }
    }

    private AssetHolding holdingOf(long walletId, String symbol) {
        if (symbol == null) return null;
        try {
            return walletService.getWalletDetail(walletId).getHoldings().stream()
                    .filter(h -> symbol.equalsIgnoreCase(h.getSymbol()))
                    .findFirst().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private String priceText(String symbol) {
        if (symbol == null) return "";
        try {
            Map<String, CoinPrice> p = marketPrices(symbol);
            CoinPrice cp = p.get(symbol.toUpperCase());
            return cp != null ? symbol + ": " + usd(cp.priceUsd()) : symbol + ": N/A";
        } catch (Exception e) {
            return symbol + ": N/A";
        }
    }

    // ============================ QUOTE ===================================

    private TradeOrder buildOrder() {
        WalletSummary w = walletBox.getValue();
        if (w == null) { showAlert(Alert.AlertType.WARNING, "No wallet", "Select a wallet first."); return null; }
        TradeOrder o = new TradeOrder();
        o.setWalletId(w.getWallet().getId());
        try {
            if (tabBuy.isSelected()) {
                o.setType(TradeOrder.Type.BUY);
                o.setToSymbol(buyCoinBox.getValue() != null ? buyCoinBox.getValue().getSymbol() : null);
                o.setAmountMode("Coin".equals(buyModeBox.getValue())
                        ? TradeOrder.AmountMode.CRYPTO : TradeOrder.AmountMode.USD);
                o.setAmount(parseAmount(buyAmountField.getText()));
            } else if (tabSell.isSelected()) {
                o.setType(TradeOrder.Type.SELL);
                o.setFromSymbol(sellCoinBox.getValue() != null ? sellCoinBox.getValue().getSymbol() : null);
                o.setAmount(parseAmount(sellAmountField.getText()));
            } else {
                o.setType(TradeOrder.Type.SWAP);
                o.setFromSymbol(swapFromBox.getValue() != null ? swapFromBox.getValue().getSymbol() : null);
                o.setToSymbol(swapToBox.getValue() != null ? swapToBox.getValue().getSymbol() : null);
                o.setAmount(parseAmount(swapAmountField.getText()));
            }
        } catch (NumberFormatException e) {
            showAlert(Alert.AlertType.WARNING, "Invalid amount", "Enter a positive number.");
            return null;
        }
        return o;
    }

    private BigDecimal parseAmount(String text) {
        if (text == null || text.isBlank()) throw new NumberFormatException("empty");
        return new BigDecimal(text.trim().replace(",", ""));
    }

    @FXML private void onGetQuote() {
        TradeOrder order = buildOrder();
        if (order == null) return;
        quoteBtn.setDisable(true);
        clearQuote();

        javafx.concurrent.Task<TradeQuote> task = new javafx.concurrent.Task<>() {
            @Override protected TradeQuote call() { return tradingService.createQuote(order); }
        };
        task.setOnSucceeded(e -> {
            quoteBtn.setDisable(false);
            currentQuote = task.getValue();
            renderQuote(currentQuote);
            startExpiryTicker(currentQuote);
            // Dev hook: -Dcryptovault.confirm=1 opens the confirmation dialog
            // right after the quote renders (for screenshots / QA).
            if (com.cryptovault.utils.DevMode.isEnabled()
                    && System.getProperty("cryptovault.confirm") != null) {
                javafx.application.Platform.runLater(this::onConfirm);
            }
        });
        task.setOnFailed(e -> {
            quoteBtn.setDisable(false);
            Throwable cause = e.getSource().getException();
            showAlert(Alert.AlertType.WARNING, "Quote failed",
                    cause != null ? cause.getMessage() : "Could not create quote.");
        });
        new Thread(task, "trade-quote").start();
    }

    private void renderQuote(TradeQuote q) {
        quotePanel.setVisible(true);
        quotePanel.setManaged(true);

        String youPay, youReceive;
        switch (q.getOrder().getType()) {
            case BUY -> {
                youPay = usd(q.getUsdDebit()) + " USD";
                youReceive = qty(q.getDestQuantity()) + " " + q.getToSymbol();
            }
            case SELL -> {
                youPay = qty(q.getSourceQuantity()) + " " + q.getFromSymbol();
                youReceive = usd(q.getUsdCredit()) + " USD";
            }
            default -> {
                youPay = qty(q.getSourceQuantity()) + " " + q.getFromSymbol();
                youReceive = qty(q.getDestQuantity()) + " " + q.getToSymbol();
            }
        }
        qPay.setText(youPay);
        qReceive.setText(youReceive);
        qPrice.setText(usd(priceForDisplay(q)) + "  ·  " + q.getFromSymbol()
                + (q.getToSymbol() != null && !"USD".equals(q.getToSymbol())
                        ? " → " + q.getToSymbol() : ""));
        qGross.setText(usd(q.getGrossUsd()));
        qFee.setText(usd(q.getFeeUsd()) + " (simulated)");
        qNet.setText(q.getOrder().getType() == TradeOrder.Type.SELL
                ? usd(q.getUsdCredit()) + " USD credited"
                : q.getOrder().getType() == TradeOrder.Type.BUY
                        ? usd(q.getUsdDebit()) + " USD debited"
                        : usd(q.getNetUsd()) + " USD value");

        boolean hasPl = q.getRealizedPlUsd() != null;
        qPlRow.setVisible(hasPl); qPlRow.setManaged(hasPl);
        qPl.setVisible(hasPl); qPl.setManaged(hasPl);
        if (hasPl) {
            qPl.setText(usd(q.getRealizedPlUsd()) + " (est.)");
            qPl.setStyle("-fx-text-fill:" + (q.getRealizedPlUsd().signum() >= 0 ? "#5FBF8F" : "#E5786D") + ";");
        }

        confirmBtn.setDisable(false);
        updateExpiryLabel(q);
    }

    private BigDecimal priceForDisplay(TradeQuote q) {
        return switch (q.getOrder().getType()) {
            case BUY -> q.getToPriceUsd();
            case SELL -> q.getFromPriceUsd();
            case SWAP -> q.getToPriceUsd(); // show dest price; source shown in pay line
        };
    }

    private void startExpiryTicker(TradeQuote q) {
        if (expiryTimeline != null) expiryTimeline.stop();
        expiryTimeline = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            if (currentQuote != q) { expiryTimeline.stop(); return; }
            updateExpiryLabel(q);
            if (java.time.Instant.now().isAfter(q.getExpiresAt())) {
                quoteExpiry.setText("EXPIRED — get a new quote");
                quoteExpiry.setStyle("-fx-text-fill:#E5786D;");
                confirmBtn.setDisable(true);
                expiryTimeline.stop();
            }
        }));
        expiryTimeline.setCycleCount(Timeline.INDEFINITE);
        expiryTimeline.play();
    }

    private void updateExpiryLabel(TradeQuote q) {
        long secs = java.time.Duration.between(java.time.Instant.now(), q.getExpiresAt()).getSeconds();
        if (secs < 0) secs = 0;
        quoteExpiry.setText("Expires in " + secs + "s");
        quoteExpiry.setStyle("-fx-text-fill:" + (secs <= 10 ? "#E5786D" : "#9C968B") + ";");
    }

    private void clearQuote() {
        currentQuote = null;
        if (expiryTimeline != null) { expiryTimeline.stop(); expiryTimeline = null; }
        quotePanel.setVisible(false);
        quotePanel.setManaged(false);
    }

    @FXML private void onCancelQuote() { clearQuote(); }

    // ============================ EXECUTE =================================

    @FXML private void onConfirm() {
        if (currentQuote == null) return;
        TradeQuote q = currentQuote;

        // Confirmation dialog with full breakdown.
        Alert confirm = com.cryptovault.utils.DarkDialogs.alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Confirm trade");
        confirm.setHeaderText(q.getOrder().getType() + " — simulated trade");
        confirm.setContentText(switch (q.getOrder().getType()) {
            case BUY -> "Pay " + usd(q.getUsdDebit()) + " USD\n"
                    + "Receive ~" + qty(q.getDestQuantity()) + " " + q.getToSymbol() + "\n"
                    + "Fee (simulated): " + usd(q.getFeeUsd());
            case SELL -> "Sell " + qty(q.getSourceQuantity()) + " " + q.getFromSymbol() + "\n"
                    + "Receive ~" + usd(q.getUsdCredit()) + " USD\n"
                    + "Fee (simulated): " + usd(q.getFeeUsd());
            case SWAP -> "Swap " + qty(q.getSourceQuantity()) + " " + q.getFromSymbol()
                    + " → ~" + qty(q.getDestQuantity()) + " " + q.getToSymbol() + "\n"
                    + "Fee (simulated): " + usd(q.getFeeUsd());
        });
        confirm.initOwner(quotePanel.getScene().getWindow());
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;

        // Prevent double submission.
        confirmBtn.setDisable(true);
        quoteBtn.setDisable(true);

        javafx.concurrent.Task<TradeResult> task = new javafx.concurrent.Task<>() {
            @Override protected TradeResult call() { return tradingService.executeQuote(q.getQuoteId()); }
        };
        task.setOnSucceeded(e -> {
            TradeResult r = task.getValue();
            clearQuote();
            quoteBtn.setDisable(false);
            showAlert(Alert.AlertType.INFORMATION, "Trade executed",
                    r.getType() + " complete.\nReference: " + r.getTradeGroupId().substring(0, 8));
            loadTrades();
            refreshPriceInfo();
        });
        task.setOnFailed(e -> {
            quoteBtn.setDisable(false);
            confirmBtn.setDisable(false);
            Throwable cause = e.getSource().getException();
            String msg = cause != null ? cause.getMessage() : "Trade failed";
            if (cause instanceof QuoteExpiredException || cause instanceof PriceChangedException) {
                clearQuote();
                showAlert(Alert.AlertType.WARNING, "Quote invalid", msg + "\nPlease request a new quote.");
            } else {
                showAlert(Alert.AlertType.ERROR, "Trade failed", msg);
            }
            loadTrades();
            refreshPriceInfo();
        });
        new Thread(task, "trade-exec").start();
    }

    // ============================ UTILS ===================================

    private static String usd(BigDecimal v) {
        return v == null ? "—" : USD_FMT.format(v.setScale(2, RoundingMode.HALF_UP));
    }

    private static String qty(BigDecimal v) {
        return v == null ? "—" : QTY_FMT.format(v.stripTrailingZeros());
    }

    private void showAlert(Alert.AlertType type, String title, String msg) {
        Alert a = com.cryptovault.utils.DarkDialogs.alert(type);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }
}
