package com.cryptovault.controller;

import com.cryptovault.model.Transaction;
import com.cryptovault.model.User;
import com.cryptovault.security.Authorization;
import com.cryptovault.service.AdminService;
import com.cryptovault.service.impl.AdminServiceImpl;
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
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admin transaction monitor — read-only, platform-wide ledger view.
 * All access goes through {@link AdminService}, which enforces
 * {@code requireAdmin()} on every call.
 */
public class AdminTransactionsController {

    private static final int PAGE_SIZE = 25;

    private static final Map<String, String> TYPE_FILTERS = new LinkedHashMap<>();
    static {
        TYPE_FILTERS.put("All types", null);
        TYPE_FILTERS.put("Deposit", "DEPOSIT");
        TYPE_FILTERS.put("Buy", "BUY");
        TYPE_FILTERS.put("Sell", "SELL");
        TYPE_FILTERS.put("Swap buy", "SWAP_BUY");
        TYPE_FILTERS.put("Swap sell", "SWAP_SELL");
        TYPE_FILTERS.put("Wallet transfer", "WALLET_TRANSFER");
        TYPE_FILTERS.put("Send", "SEND");
        TYPE_FILTERS.put("Receive", "RECEIVE");
    }

    @FXML private ComboBox<String> typeBox;
    @FXML private ComboBox<User> userBox;
    @FXML private TableView<Transaction> txTable;
    @FXML private TableColumn<Transaction, String> colTime;
    @FXML private TableColumn<Transaction, String> colUser;
    @FXML private TableColumn<Transaction, String> colType;
    @FXML private TableColumn<Transaction, String> colAsset;
    @FXML private TableColumn<Transaction, String> colQty;
    @FXML private TableColumn<Transaction, String> colTotal;
    @FXML private TableColumn<Transaction, String> colWallet;
    @FXML private TableColumn<Transaction, String> colStatus;
    @FXML private TableColumn<Transaction, String> colRef;
    @FXML private Button prevBtn;
    @FXML private Button nextBtn;
    @FXML private Label pageLabel;
    @FXML private Label totalLabel;

    private final AdminService adminService = new AdminServiceImpl();

    private int page;
    private int total;

    private static final NumberFormat USD = NumberFormat.getCurrencyInstance(Locale.US);
    private static final NumberFormat QTY = NumberFormat.getNumberInstance(Locale.US);
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm", Locale.US);

    @FXML
    public void initialize() {
        Authorization.requireAdmin();

        typeBox.getItems().addAll(TYPE_FILTERS.keySet());
        typeBox.getSelectionModel().select("All types");

        userBox.setConverter(new StringConverter<>() {
            @Override public String toString(User u) {
                return u == null ? "All users" : u.getUsername();
            }
            @Override public User fromString(String s) { return null; }
        });
        userBox.getItems().add(null);
        userBox.getItems().addAll(adminService.listUsers());
        userBox.getSelectionModel().selectFirst();

        typeBox.setOnAction(e -> { page = 0; reload(); });
        userBox.setOnAction(e -> { page = 0; reload(); });

        setupTable();
        reload();
    }

    private void setupTable() {
        colTime.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getCreatedAt() != null
                        ? d.getValue().getCreatedAt().format(DATE_FMT) : "—"));
        colUser.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getUsername() != null ? d.getValue().getUsername() : "#" + d.getValue().getUserId()));
        colType.setCellValueFactory(d -> new SimpleStringProperty(
                TransactionLabels.typeLabel(d.getValue())));
        // Type badges: "Initial Grant" for the virtual starting deposit,
        // color-coded inflow/outflow/trade categories for readability.
        colType.setCellFactory(c -> new javafx.scene.control.TableCell<>() {
            private final Label badge = new Label();
            {
                badge.getStyleClass().add("badge");
            }
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                Transaction t = empty || getTableRow() == null ? null : getTableRow().getItem();
                if (t == null) { setGraphic(null); return; }
                badge.setText(TransactionLabels.isStartingFunds(t)
                        ? "Initial Grant" : item);
                badge.getStyleClass().setAll("badge", typeBadge(t));
                setGraphic(badge);
            }
        });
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
        colRef.setCellValueFactory(d -> new SimpleStringProperty(shortRef(d.getValue())));

        txTable.setPlaceholder(new Label("No transactions found."));
        // Constrained resize: columns share the viewport width — no
        // horizontal scrollbar inside the table.
        txTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
    }

    private void reload() {
        try {
            String type = TYPE_FILTERS.get(typeBox.getValue());
            User u = userBox.getValue();
            Long userId = u != null ? u.getId() : null;
            List<Transaction> rows = adminService.listTransactions(
                    type, userId, page * PAGE_SIZE, PAGE_SIZE);
            total = (int) adminService.countTransactions(type, userId);
            txTable.getItems().setAll(rows);
        } catch (RuntimeException e) {
            txTable.getItems().clear();
            total = 0;
        }
        updatePager();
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

    /** Badge class per transaction type — SEND/RECEIVE pairs stay readable. */
    private static String typeBadge(Transaction t) {
        if (TransactionLabels.isStartingFunds(t)) return "badge-info";
        if (t.getType() == null) return "badge-neutral";
        return switch (t.getType()) {
            case "DEPOSIT", "RECEIVE", "SWAP_BUY" -> "badge-success";
            case "SEND", "SWAP_SELL" -> "badge-neutral";
            case "BUY", "SELL" -> "badge-purple";
            default -> "badge-neutral";
        };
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

    private static String shortRef(Transaction t) {
        String u = t.getTransactionUuid();
        return u != null && u.length() >= 8 ? u.substring(0, 8) : (u != null ? u : "—");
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

    /** Export all transactions matching the current type/user filters to CSV. */
    @FXML
    private void onExport() {
        java.io.File file = pickCsvFile("cryptovault-transactions-");
        if (file == null) return;
        try {
            String type = TYPE_FILTERS.get(typeBox.getValue());
            User u = userBox.getValue();
            Long userId = u != null ? u.getId() : null;
            // Page through the result set in 10k chunks to avoid one giant query.
            try (java.io.PrintWriter w = new java.io.PrintWriter(
                    new java.io.OutputStreamWriter(new java.io.FileOutputStream(file),
                            java.nio.charset.StandardCharsets.UTF_8))) {
                w.println("timestamp,uuid,user,type,asset,symbol,quantity,"
                        + "price,total,fee,wallet,status,reference");
                int offset = 0;
                List<Transaction> chunk;
                do {
                    chunk = adminService.listTransactions(type, userId, offset, 10000);
                    for (Transaction t : chunk) {
                        w.println(csv(t.getCreatedAt() != null
                                        ? t.getCreatedAt().format(DATE_FMT) : "") + ","
                                + csv(t.getTransactionUuid()) + ","
                                + csv(t.getUsername()) + ","
                                + csv(TransactionLabels.typeLabel(t)) + ","
                                + csv(t.getCryptoName()) + ","
                                + csv(t.getCryptoSymbol()) + ","
                                + csv(fmtQty(t.getQuantity())) + ","
                                + csv(t.getPricePerUnit() != null
                                        ? t.getPricePerUnit().toPlainString() : "") + ","
                                + csv(t.getTotalAmount() != null
                                        ? t.getTotalAmount().toPlainString() : "") + ","
                                + csv(t.getFeeAmount() != null
                                        ? t.getFeeAmount().toPlainString() : "") + ","
                                + csv(t.getWalletName()) + ","
                                + csv(statusLabel(t.getStatus())) + ","
                                + csv(t.getDescription()));
                    }
                    offset += chunk.size();
                } while (chunk.size() == 10000);
            }
        } catch (java.io.IOException ex) {
            showError("Export failed", ex.getMessage());
        } catch (RuntimeException ex) {
            showError("Export failed", ex.getMessage());
        }
    }

    private java.io.File pickCsvFile(String prefix) {
        javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle("Export CSV");
        fc.setInitialFileName(prefix + java.time.LocalDate.now() + ".csv");
        fc.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("CSV files", "*.csv"));
        return fc.showSaveDialog(txTable.getScene().getWindow());
    }

    private static String csv(String v) {
        return v == null ? "" : "\"" + v.replace("\"", "\"\"") + "\"";
    }

    private static void showError(String title, String msg) {
        javafx.scene.control.Alert a = com.cryptovault.utils.DarkDialogs.alert(
                javafx.scene.control.Alert.AlertType.ERROR);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }
}
