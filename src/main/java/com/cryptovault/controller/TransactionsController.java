package com.cryptovault.controller;

import com.cryptovault.model.Transaction;
import com.cryptovault.model.Wallet;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.TransactionHistoryService;
import com.cryptovault.service.impl.TransactionHistoryServiceImpl;
import com.cryptovault.utils.TransactionLabels;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Transactions — the user's full ledger with type, wallet and date-range
 * filters plus pagination. All data access goes through
 * {@link TransactionHistoryService}; the user id is always derived from
 * the session inside the service.
 */
public class TransactionsController implements Navigable {

    private static final int PAGE_SIZE = 20;

    /** Filter display label → raw transaction type. */
    private static final Map<String, String> TYPE_FILTERS = new LinkedHashMap<>();
    static {
        TYPE_FILTERS.put("All types", null);
        TYPE_FILTERS.put("Deposit", "DEPOSIT");
        TYPE_FILTERS.put("Buy", "BUY");
        TYPE_FILTERS.put("Sell", "SELL");
        TYPE_FILTERS.put("Swap buy", "SWAP_BUY");
        TYPE_FILTERS.put("Swap sell", "SWAP_SELL");
        TYPE_FILTERS.put("Send", "SEND");
        TYPE_FILTERS.put("Receive", "RECEIVE");
    }

    @FXML private ComboBox<String> typeBox;
    @FXML private ComboBox<Wallet> walletBox;
    @FXML private ComboBox<String> periodBox;
    @FXML private TableView<Transaction> txTable;
    @FXML private TableColumn<Transaction, String> colType;
    @FXML private TableColumn<Transaction, String> colAsset;
    @FXML private TableColumn<Transaction, String> colQty;
    @FXML private TableColumn<Transaction, String> colTotal;
    @FXML private TableColumn<Transaction, String> colWallet;
    @FXML private TableColumn<Transaction, String> colStatus;
    @FXML private TableColumn<Transaction, String> colDate;
    @FXML private Button prevBtn;
    @FXML private Button nextBtn;
    @FXML private Label pageLabel;
    @FXML private Label totalLabel;

    private final TransactionHistoryService service = new TransactionHistoryServiceImpl();
    private NavigationService navigation;

    private int page; // 0-based
    private int total;

    private static final NumberFormat USD = NumberFormat.getCurrencyInstance(Locale.US);
    private static final NumberFormat QTY = NumberFormat.getNumberInstance(Locale.US);
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm", Locale.US);

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        typeBox.getItems().addAll(TYPE_FILTERS.keySet());
        typeBox.getSelectionModel().select("All types");

        walletBox.setConverter(new StringConverter<>() {
            @Override public String toString(Wallet w) {
                return w == null ? "All wallets"
                        : w.getName() + (w.isDefault() ? " ★" : "");
            }
            @Override public Wallet fromString(String s) { return null; }
        });
        walletBox.getItems().add(null); // "All wallets" row
        for (Wallet w : service.wallets()) walletBox.getItems().add(w);
        walletBox.getSelectionModel().selectFirst();
        // Long wallet names clip inside the combo — expose the full name.
        walletBox.valueProperty().addListener((o, a, b) -> {
            Wallet w = walletBox.getValue();
            walletBox.setTooltip(w == null ? null
                    : new javafx.scene.control.Tooltip(w.getName()));
        });

        periodBox.getItems().addAll("All time", "Today", "Last 7 days",
                "Last 30 days", "Last 90 days");
        periodBox.getSelectionModel().select("All time");

        typeBox.setOnAction(e -> { page = 0; reload(); });
        walletBox.setOnAction(e -> { page = 0; reload(); });
        periodBox.setOnAction(e -> { page = 0; reload(); });

        setupTable();
        reload();
    }

    private void setupTable() {
        colType.setCellValueFactory(d -> new SimpleStringProperty(
                TransactionLabels.typeLabel(d.getValue())));
        colAsset.setCellValueFactory(d -> new SimpleStringProperty(
                (d.getValue().getCryptoSymbol() != null ? d.getValue().getCryptoSymbol() : "?")
                        + (d.getValue().getCryptoName() != null
                                ? " · " + d.getValue().getCryptoName() : "")));
        colQty.setCellValueFactory(d -> new SimpleStringProperty(
                fmtQty(d.getValue().getQuantity())));
        colTotal.setCellValueFactory(d -> new SimpleStringProperty(
                usd(d.getValue().getTotalAmount())));
        colWallet.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getWalletName() != null ? d.getValue().getWalletName() : "—"));
        colStatus.setCellValueFactory(d -> new SimpleStringProperty(
                statusLabel(d.getValue().getStatus())));
        colDate.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getCreatedAt() != null
                        ? d.getValue().getCreatedAt().format(DATE_FMT) : "—"));
        txTable.setPlaceholder(new Label("No transactions match the current filters."));
        // Unconstrained: columns keep readable widths and the table scrolls
        // horizontally on narrow windows instead of truncating cells.
        txTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
    }

    private void reload() {
        try {
            String type = TYPE_FILTERS.get(typeBox.getValue());
            Wallet w = walletBox.getValue();
            Long walletId = w != null ? w.getId() : null;
            LocalDate[] range = periodRange();
            List<Transaction> rows = service.list(type, range[0], range[1],
                    walletId, page * PAGE_SIZE, PAGE_SIZE);
            total = service.count(type, range[0], range[1], walletId);
            txTable.getItems().setAll(rows);
        } catch (RuntimeException e) {
            txTable.getItems().clear();
            total = 0;
        }
        updatePager();
    }

    /** Maps the period combo to an inclusive [from, to] date range. */
    private LocalDate[] periodRange() {
        LocalDate today = LocalDate.now();
        return switch (periodBox.getValue() == null ? "All time" : periodBox.getValue()) {
            case "Today" -> new LocalDate[]{today, today};
            case "Last 7 days" -> new LocalDate[]{today.minusDays(6), today};
            case "Last 30 days" -> new LocalDate[]{today.minusDays(29), today};
            case "Last 90 days" -> new LocalDate[]{today.minusDays(89), today};
            default -> new LocalDate[]{null, null};
        };
    }

    @FXML
    private void onPrevPage() {
        if (page > 0) { page--; reload(); }
    }

    @FXML
    private void onNextPage() {
        if ((page + 1) * PAGE_SIZE < total) { page++; reload(); }
    }

    private void updatePager() {
        int pages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.min(page, pages - 1);
        pageLabel.setText("Page " + (page + 1) + " of " + pages);
        totalLabel.setText(total + " transaction" + (total == 1 ? "" : "s"));
        prevBtn.setDisable(page == 0);
        nextBtn.setDisable((page + 1) * PAGE_SIZE >= total);
    }

    private static String statusLabel(String s) {
        if (s == null) return "—";
        return switch (s) {
            case "COMPLETED" -> "Completed";
            case "PENDING" -> "Pending";
            case "FAILED" -> "Failed";
            case "CANCELLED" -> "Cancelled";
            default -> s;
        };
    }

    private static String usd(BigDecimal v) {
        return v == null ? "—" : USD.format(v);
    }

    private static String fmtQty(BigDecimal v) {
        if (v == null) return "—";
        return v.stripTrailingZeros().scale() > 8
                ? String.format(Locale.US, "%.8f", v)
                : QTY.format(v);
    }
}
