package com.cryptovault.controller;

import com.cryptovault.components.StatCard;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.Wallet;
import com.cryptovault.model.WalletDetail;
import com.cryptovault.model.WalletSummary;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.WalletService;
import com.cryptovault.service.WalletTransferService;
import com.cryptovault.service.impl.WalletServiceImpl;
import com.cryptovault.service.impl.WalletTransferServiceImpl;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wallet management — overview cards, wallet detail (assets + history),
 * create/rename/delete/set-default dialogs, internal transfer dialog.
 * All data via WalletService / WalletTransferService (user-scoped).
 */
public class WalletsController implements Navigable {

    // ---- overview ----
    @FXML private Label overviewSubtitle;
    @FXML private ProgressIndicator overviewLoading;
    @FXML private HBox overviewStatsRow;
    @FXML private FlowPane walletCards;
    @FXML private Label walletsEmpty;
    @FXML private ScrollPane overviewPane;

    // ---- detail ----
    @FXML private ScrollPane detailPane;
    @FXML private ProgressIndicator detailLoading;
    @FXML private Label detailName;
    @FXML private Label defaultBadge;
    @FXML private Label detailMeta;
    @FXML private Label detailValue;
    @FXML private Label detailPl;
    @FXML private Button setDefaultBtn;
    @FXML private TableView<AssetHolding> assetsTable;
    @FXML private TableColumn<AssetHolding, String> colAsset;
    @FXML private TableColumn<AssetHolding, String> colQty;
    @FXML private TableColumn<AssetHolding, String> colAvg;
    @FXML private TableColumn<AssetHolding, String> colPrice;
    @FXML private TableColumn<AssetHolding, String> colValue;
    @FXML private TableColumn<AssetHolding, String> colPl;
    @FXML private Label assetsEmpty;
    @FXML private Label assetCountLabel;
    @FXML private TableView<Transaction> txTable;
    @FXML private TableColumn<Transaction, String> colTxType;
    @FXML private TableColumn<Transaction, String> colTxAsset;
    @FXML private TableColumn<Transaction, String> colTxQty;
    @FXML private TableColumn<Transaction, String> colTxTotal;
    @FXML private TableColumn<Transaction, String> colTxStatus;
    @FXML private TableColumn<Transaction, String> colTxDate;
    @FXML private TableColumn<Transaction, String> colTxRef;
    @FXML private Label txEmpty;

    private final WalletService walletService = new WalletServiceImpl();
    private final WalletTransferService transferService = new WalletTransferServiceImpl();
    private NavigationService navigation;

    private WalletDetail currentDetail;

    private static final NumberFormat USD = NumberFormat.getCurrencyInstance(Locale.US);
    private static final NumberFormat PLAIN = NumberFormat.getNumberInstance(Locale.US);
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm", Locale.US);

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        setupAssetsTable();
        setupTxTable();
        // Unconstrained: columns keep readable widths and scroll horizontally
        // on narrow windows instead of truncating headers and cell text.
        assetsTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        txTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        loadOverview();
    }

    // ============================ TABLES ==================================

    private void setupAssetsTable() {
        colAsset.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                (d.getValue().getName() != null ? d.getValue().getName() : "?")
                        + "  ·  " + (d.getValue().getSymbol() != null ? d.getValue().getSymbol() : "")));
        colQty.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                fmtQty(d.getValue().getQuantity())));
        colAvg.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getAvgBuyPrice() != null
                        && d.getValue().getAvgBuyPrice().signum() > 0
                        ? usd(d.getValue().getAvgBuyPrice()) : "—"));
        colPrice.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().isPriceAvailable() ? usd(d.getValue().getCurrentPrice()) : "N/A"));
        colValue.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                usd(d.getValue().getCurrentValue() != null
                        ? d.getValue().getCurrentValue() : BigDecimal.ZERO)));
        colPl.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().isPriceAvailable() && d.getValue().getUnrealizedPl() != null
                        ? usd(d.getValue().getUnrealizedPl()) : "N/A"));

        colPl.setCellFactory(c -> new TableCell<>() {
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
                AssetHolding h = getTableRow().getItem();
                label.setText(item);
                label.getStyleClass().removeAll("delta-up", "delta-down");
                if (h.isPriceAvailable() && h.getUnrealizedPl() != null) {
                    label.getStyleClass().add(
                            h.getUnrealizedPl().signum() >= 0 ? "delta-up" : "delta-down");
                }
                setGraphic(label);
            }
        });
    }

    private void setupTxTable() {
        colTxType.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                com.cryptovault.utils.TransactionLabels.typeLabel(d.getValue())));
        colTxAsset.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                (d.getValue().getCryptoSymbol() != null ? d.getValue().getCryptoSymbol() : "?")
                        + " · " + fmtQty(d.getValue().getQuantity())));
        colTxQty.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                fmtQty(d.getValue().getQuantity())));
        colTxTotal.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                usd(d.getValue().getTotalAmount())));
        colTxStatus.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                statusLabel(d.getValue().getStatus())));
        colTxDate.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getCreatedAt() != null
                        ? d.getValue().getCreatedAt().format(DATE_FMT) : "—"));
        colTxRef.setCellValueFactory(d -> new javafx.beans.property.SimpleStringProperty(
                d.getValue().getDescription() != null && !d.getValue().getDescription().isBlank()
                        ? d.getValue().getDescription()
                        : shortUuid(d.getValue().getTransactionUuid())));
    }

    private String statusLabel(String s) {
        if (s == null) return "—";
        return switch (s) {
            case "COMPLETED" -> "Completed";
            case "PENDING" -> "Pending";
            case "FAILED" -> "Failed";
            case "CANCELLED" -> "Cancelled";
            default -> s;
        };
    }

    private String shortUuid(String uuid) {
        return uuid != null && uuid.length() > 8 ? uuid.substring(0, 8) : (uuid != null ? uuid : "—");
    }

    // ============================ OVERVIEW =================================

    private void loadOverview() {
        overviewLoading.setVisible(true);
        overviewLoading.setManaged(true);
        Task<List<WalletSummary>> task = new Task<>() {
            @Override
            protected List<WalletSummary> call() {
                return walletService.listWallets();
            }
        };
        task.setOnSucceeded(e -> {
            overviewLoading.setVisible(false);
            overviewLoading.setManaged(false);
            renderOverview(task.getValue());
        });
        task.setOnFailed(e -> {
            overviewLoading.setVisible(false);
            overviewLoading.setManaged(false);
            overviewSubtitle.setText("Could not load wallets.");
        });
        new Thread(task, "wallets-load").start();
    }

    private void renderOverview(List<WalletSummary> wallets) {
        walletCards.getChildren().clear();
        overviewStatsRow.getChildren().clear();

        int totalAssets = 0;
        int totalUnpriced = 0;
        BigDecimal totalValue = BigDecimal.ZERO;
        Wallet def = null;
        for (WalletSummary s : wallets) {
            totalAssets += s.getAssetCount();
            totalUnpriced += s.getUnpricedCount();
            totalValue = totalValue.add(s.getTotalValueUsd());
            if (s.getWallet().isDefault()) def = s.getWallet();
            walletCards.getChildren().add(buildWalletCard(s));
        }

        StatCard count = new StatCard("Wallets");
        count.setValue(String.valueOf(wallets.size()));
        count.setAccent("#D4AF6A");
        overviewStatsRow.getChildren().add(count);

        StatCard value = new StatCard("Total portfolio value");
        value.setValue(wallets.isEmpty() ? "—" : usd(totalValue));
        if (totalUnpriced > 0) {
            value.setNote(totalUnpriced + (totalUnpriced == 1 ? " asset" : " assets") + " unpriced — valued at cost");
        }
        overviewStatsRow.getChildren().add(value);

        StatCard assets = new StatCard("Assets held");
        assets.setValue(String.valueOf(totalAssets));
        assets.setAccent("#E8C88F");
        overviewStatsRow.getChildren().add(assets);

        StatCard defCard = new StatCard("Default wallet");
        defCard.setValue(def != null ? def.getName() : "—");
        overviewStatsRow.getChildren().add(defCard);

        overviewStatsRow.getChildren().forEach(c -> HBox.setHgrow(c, Priority.ALWAYS));
        overviewSubtitle.setText(wallets.size() + (wallets.size() == 1 ? " wallet" : " wallets")
                + " · " + totalAssets + (totalAssets == 1 ? " asset" : " assets"));

        walletsEmpty.setVisible(wallets.isEmpty());
        walletsEmpty.setManaged(wallets.isEmpty());

        // Dev hooks (require -Dcryptovault.dev=true):
        //   -Dcryptovault.walletdetail=<name|id>, -Dcryptovault.transfer=1
        boolean dev = com.cryptovault.utils.DevMode.isEnabled();
        String detailProp = dev ? System.getProperty("cryptovault.walletdetail") : null;
        if (detailProp != null && !wallets.isEmpty()) {
            WalletSummary match = wallets.stream()
                    .filter(s -> s.getWallet().getName().equalsIgnoreCase(detailProp)
                            || String.valueOf(s.getWallet().getId()).equals(detailProp))
                    .findFirst().orElse(wallets.get(0));
            javafx.application.Platform.runLater(() -> openDetail(match));
        }
        if (dev && System.getProperty("cryptovault.transfer") != null) {
            javafx.application.Platform.runLater(() -> showTransferDialog(null));
        }
    }

    private VBox buildWalletCard(WalletSummary s) {
        Wallet w = s.getWallet();
        VBox card = new VBox(8);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(16, 18, 16, 18));
        card.setPrefWidth(300);

        HBox titleRow = new HBox(8);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        Label name = new Label(w.getName());
        name.setFont(Font.font("Manrope", FontWeight.BOLD, 15));
        name.setStyle("-fx-text-fill: #F4EFE6;");
        name.setTooltip(new javafx.scene.control.Tooltip(w.getName()));
        titleRow.getChildren().add(name);
        if (w.isDefault()) {
            Label badge = new Label("DEFAULT");
            badge.getStyleClass().add("badge");
            badge.getStyleClass().add("badge-purple");
            titleRow.getChildren().add(badge);
        }

        Label meta = new Label("#" + w.getId() + " · " + w.getType()
                + (w.getCreatedAt() != null
                        ? " · " + w.getCreatedAt().format(
                                DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
                        : ""));
        meta.getStyleClass().add("page-subtitle");

        Label value = new Label(s.getAssetCount() > 0 ? usd(s.getTotalValueUsd()) : "—");
        value.setFont(Font.font("Manrope", FontWeight.BOLD, 20));
        value.setStyle("-fx-text-fill: #F4EFE6;");

        Label assets = new Label(s.getAssetCount() + (s.getAssetCount() == 1 ? " asset" : " assets")
                + (s.getUnpricedCount() > 0 ? " · " + s.getUnpricedCount() + " at cost" : ""));
        assets.getStyleClass().add("page-subtitle");

        Button open = new Button("Open wallet");
        open.getStyleClass().add("btn-secondary");
        open.setMaxWidth(Double.MAX_VALUE);
        open.setOnAction(e -> openDetail(s));

        card.getChildren().addAll(titleRow, meta, value, assets, open);
        return card;
    }

    // ============================ DETAIL ===================================

    private void openDetail(WalletSummary s) {
        detailLoading.setVisible(true);
        detailLoading.setManaged(true);
        Task<WalletDetail> task = new Task<>() {
            @Override
            protected WalletDetail call() {
                return walletService.getWalletDetail(s.getWallet().getId());
            }
        };
        task.setOnSucceeded(e -> {
            detailLoading.setVisible(false);
            detailLoading.setManaged(false);
            currentDetail = task.getValue();
            renderDetail(currentDetail);
            overviewPane.setVisible(false);
            overviewPane.setManaged(false);
            detailPane.setVisible(true);
            detailPane.setManaged(true);
        });
        task.setOnFailed(e -> {
            detailLoading.setVisible(false);
            detailLoading.setManaged(false);
            Throwable cause = task.getException();
            showAlert(Alert.AlertType.ERROR, "Could not load wallet",
                    cause != null && cause.getMessage() != null ? cause.getMessage() : "Unknown error");
        });
        new Thread(task, "wallet-detail").start();
    }

    private void renderDetail(WalletDetail d) {
        Wallet w = d.getWallet();
        detailName.setText(w.getName());
        detailName.setTooltip(new javafx.scene.control.Tooltip(w.getName()));
        defaultBadge.setVisible(w.isDefault());
        defaultBadge.setManaged(w.isDefault());
        long unpriced = d.getHoldings().stream().filter(h -> !h.isPriceAvailable()).count();
        detailMeta.setText("Wallet #" + w.getId() + " · " + w.getType()
                + (unpriced > 0 ? " · " + unpriced + (unpriced == 1 ? " holding" : " holdings") + " at cost" : "")
                + (w.getCreatedAt() != null
                        ? " · created " + w.getCreatedAt().format(
                                DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
                        : ""));
        detailValue.setText(d.getHoldings().isEmpty() ? "—" : usd(d.getTotalValueUsd()));
        boolean positive = d.getUnrealizedPlUsd().signum() >= 0;
        detailPl.setText((positive ? "+" : "") + usd(d.getUnrealizedPlUsd())
                + " unrealized");
        detailPl.getStyleClass().removeAll("delta-up", "delta-down");
        detailPl.getStyleClass().add(positive ? "delta-up" : "delta-down");
        setDefaultBtn.setDisable(w.isDefault());
        setDefaultBtn.setText(w.isDefault() ? "Default wallet" : "Set as default");

        assetCountLabel.setText(d.getHoldings().size() + (d.getHoldings().size() == 1 ? " asset" : " assets"));
        assetsTable.setItems(FXCollections.observableArrayList(d.getHoldings()));
        boolean empty = d.getHoldings().isEmpty();
        assetsEmpty.setVisible(empty);
        assetsEmpty.setManaged(empty);

        txTable.setItems(FXCollections.observableArrayList(d.getTransactions()));
        boolean txEmptyState = d.getTransactions().isEmpty();
        txEmpty.setVisible(txEmptyState);
        txEmpty.setManaged(txEmptyState);
    }

    @FXML private void onBack() {
        detailPane.setVisible(false);
        detailPane.setManaged(false);
        overviewPane.setVisible(true);
        overviewPane.setManaged(true);
        currentDetail = null;
        loadOverview();
    }

    // ============================ ACTIONS ==================================

    @FXML private void onNewWallet() {
        TextField nameField = new TextField();
        nameField.setPromptText("e.g. Trading, Savings");
        ComboBox<Wallet.WalletType> typeBox = new ComboBox<>(
                FXCollections.observableArrayList(Wallet.WalletType.values()));
        typeBox.getSelectionModel().select(Wallet.WalletType.SPOT);

        Dialog<ButtonType> dlg = formDialog("Create wallet");
        dlg.getDialogPane().setContent(new VBox(10,
                labeled("Wallet name", nameField),
                labeled("Type", typeBox)));
        dlg.getDialogPane().setPrefWidth(380);

        dlg.showAndWait().ifPresent(btn -> {
            if (btn == ButtonType.OK) {
                runService(() -> {
                    walletService.createWallet(nameField.getText(), typeBox.getValue());
                    return null;
                }, "Wallet created", null, this::loadOverview);
            }
        });
    }

    @FXML private void onRenameWallet() {
        if (currentDetail == null) return;
        Wallet w = currentDetail.getWallet();
        TextField nameField = new TextField(w.getName());
        Dialog<ButtonType> dlg = formDialog("Rename wallet");
        dlg.getDialogPane().setContent(labeled("New name", nameField));
        dlg.showAndWait().ifPresent(btn -> {
            if (btn == ButtonType.OK) {
                runService(() -> {
                    walletService.renameWallet(w.getId(), nameField.getText());
                    return null;
                }, "Wallet renamed", null, () -> reloadDetail(w.getId()));
            }
        });
    }

    @FXML private void onSetDefault() {
        if (currentDetail == null || currentDetail.getWallet().isDefault()) return;
        Wallet w = currentDetail.getWallet();
        runService(() -> {
            walletService.setDefaultWallet(w.getId());
            return null;
        }, "Default wallet updated", null, () -> reloadDetail(w.getId()));
    }

    @FXML private void onDeleteWallet() {
        if (currentDetail == null) return;
        Wallet w = currentDetail.getWallet();
        Alert confirm = com.cryptovault.utils.DarkDialogs.alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Delete wallet");
        confirm.setHeaderText("Delete '" + w.getName() + "'?");
        confirm.setContentText("This permanently removes the wallet.\n\n"
                + "• Wallets holding assets cannot be deleted — transfer assets first.\n"
                + "• Your last wallet can never be deleted.\n"
                + "• If this is the default wallet, another wallet becomes default.");
        confirm.showAndWait().ifPresent(btn -> {
            if (btn == ButtonType.OK) {
                runService(() -> {
                    walletService.deleteWallet(w.getId());
                    return null;
                }, "Wallet deleted", null, () -> {
                    currentDetail = null;
                    detailPane.setVisible(false);
                    detailPane.setManaged(false);
                    overviewPane.setVisible(true);
                    overviewPane.setManaged(true);
                    loadOverview();
                });
            }
        });
    }

    @FXML private void onTransfer() { showTransferDialog(null); }
    @FXML private void onTransferFromDetail() {
        showTransferDialog(currentDetail != null ? currentDetail.getWallet() : null);
    }

    // ============================ TRANSFER DIALOG ============================

    private void showTransferDialog(Wallet preselectedFrom) {
        Task<List<Wallet>> walletsTask = new Task<>() {
            @Override
            protected List<Wallet> call() {
                // Reuse service listing; need raw wallets — use detail-free path.
                return walletService.listWallets().stream().map(WalletSummary::getWallet).toList();
            }
        };
        walletsTask.setOnSucceeded(e -> {
            List<Wallet> wallets = walletsTask.getValue();
            if (wallets.size() < 2) {
                showAlert(Alert.AlertType.INFORMATION, "Transfer unavailable",
                        "You need at least two wallets to transfer between them.");
                return;
            }

            ComboBox<Wallet> fromBox = new ComboBox<>(FXCollections.observableArrayList(wallets));
            ComboBox<Wallet> toBox = new ComboBox<>(FXCollections.observableArrayList(wallets));
            fromBox.setConverter(walletConverter());
            toBox.setConverter(walletConverter());
            fromBox.getSelectionModel().select(preselectedFrom != null
                    ? wallets.stream().filter(w -> w.getId() == preselectedFrom.getId()).findFirst().orElse(wallets.get(0))
                    : wallets.get(0));
            toBox.getSelectionModel().select(wallets.stream()
                    .filter(w -> w.getId() != fromBox.getValue().getId()).findFirst().orElse(wallets.get(1)));

            ComboBox<String> cryptoBox = new ComboBox<>();
            TextField qtyField = new TextField();
            qtyField.setPromptText("0.00");
            Label availableLabel = new Label("Available: —");
            availableLabel.getStyleClass().add("page-subtitle");
            Label summaryLabel = new Label();
            summaryLabel.getStyleClass().add("page-subtitle");
            summaryLabel.setWrapText(true);

            Runnable refreshCrypto = () -> {
                Wallet src = fromBox.getValue();
                cryptoBox.getItems().clear();
                availableLabel.setText("Available: —");
                if (src == null) return;
                Task<com.cryptovault.model.WalletDetail> t = new Task<>() {
                    @Override
                    protected com.cryptovault.model.WalletDetail call() {
                        return walletService.getWalletDetail(src.getId());
                    }
                };
                t.setOnSucceeded(ev -> {
                    List<AssetHolding> rows = t.getValue().getHoldings();
                    lastHoldings = rows;
                    cryptoBox.getItems().setAll(
                            rows.stream().map(AssetHolding::getSymbol).toList());
                    if (!rows.isEmpty()) cryptoBox.getSelectionModel().selectFirst();
                    updateTransferSummary(fromBox, toBox, cryptoBox, qtyField,
                            availableLabel, summaryLabel, rows);
                });
                new Thread(t, "transfer-assets").start();
            };

            fromBox.valueProperty().addListener((o, a, b) -> {
                // keep destination different
                if (toBox.getValue() != null && toBox.getValue().getId() == b.getId()) {
                    toBox.getSelectionModel().select(wallets.stream()
                            .filter(w -> w.getId() != b.getId()).findFirst().orElse(b));
                }
                refreshCrypto.run();
                updateTransferSummary(fromBox, toBox, cryptoBox, qtyField,
                        availableLabel, summaryLabel, currentHoldings(fromBox));
            });
            toBox.valueProperty().addListener((o, a, b) ->
                    updateTransferSummary(fromBox, toBox, cryptoBox, qtyField,
                            availableLabel, summaryLabel, currentHoldings(fromBox)));
            cryptoBox.valueProperty().addListener((o, a, b) ->
                    updateTransferSummary(fromBox, toBox, cryptoBox, qtyField,
                            availableLabel, summaryLabel, currentHoldings(fromBox)));
            qtyField.textProperty().addListener((o, a, b) ->
                    updateTransferSummary(fromBox, toBox, cryptoBox, qtyField,
                            availableLabel, summaryLabel, currentHoldings(fromBox)));

            refreshCrypto.run();

            Dialog<ButtonType> dlg = formDialog("Internal transfer");
            dlg.getDialogPane().setContent(new VBox(10,
                    labeled("From", fromBox),
                    labeled("To", toBox),
                    labeled("Cryptocurrency", cryptoBox),
                    labeled("Quantity", qtyField),
                    availableLabel, summaryLabel));
            dlg.getDialogPane().setPrefWidth(460);

            dlg.showAndWait().ifPresent(btn -> {
                if (btn == ButtonType.OK) {
                    Wallet from = fromBox.getValue();
                    Wallet to = toBox.getValue();
                    String sym = cryptoBox.getValue();
                    BigDecimal qty;
                    try {
                        qty = new BigDecimal(qtyField.getText().trim());
                    } catch (Exception ex) {
                        showAlert(Alert.AlertType.ERROR, "Invalid amount",
                                "Enter a valid positive number.");
                        return;
                    }
                    if (from.getId() == to.getId()) {
                        showAlert(Alert.AlertType.ERROR, "Invalid transfer",
                                "Source and destination wallets must differ.");
                        return;
                    }
                    runService(() -> {
                        transferService.transfer(from.getId(), to.getId(), sym, qty);
                        return null;
                    }, "Transfer completed",
                            "Moved " + qty.stripTrailingZeros().toPlainString() + " " + sym
                                    + " from '" + from.getName() + "' to '" + to.getName() + "'.",
                            () -> {
                                if (currentDetail != null
                                        && (currentDetail.getWallet().getId() == from.getId()
                                        || currentDetail.getWallet().getId() == to.getId())) {
                                    reloadDetail(currentDetail.getWallet().getId());
                                }
                                loadOverview();
                            });
                }
            });
        });
        new Thread(walletsTask, "wallets-for-transfer").start();
    }

    private List<AssetHolding> currentHoldings(ComboBox<Wallet> fromBox) {
        // Synchronous fallback used by summary updates before async load
        // completes; returns empty list (summary shows "—").
        return List.of();
    }

    private void updateTransferSummary(ComboBox<Wallet> fromBox, ComboBox<Wallet> toBox,
                                       ComboBox<String> cryptoBox, TextField qtyField,
                                       Label availableLabel, Label summaryLabel,
                                       List<AssetHolding> holdingsHint) {
        // holdingsHint is intentionally unused — availability is tracked via
        // the last loaded detail kept in a field below.
        Wallet from = fromBox.getValue();
        Wallet to = toBox.getValue();
        String sym = cryptoBox.getValue();
        if (from == null || to == null || sym == null) {
            summaryLabel.setText("");
            return;
        }
        AssetHolding row = lastHoldings != null
                ? lastHoldings.stream()
                        .filter(h -> sym.equalsIgnoreCase(h.getSymbol())).findFirst().orElse(null)
                : null;
        if (row != null) {
            availableLabel.setText("Available: "
                    + row.getQuantity().stripTrailingZeros().toPlainString() + " " + sym);
        } else {
            availableLabel.setText("Available: —");
        }
        String qtyText = qtyField.getText() == null ? "" : qtyField.getText().trim();
        if (!qtyText.isEmpty()) {
            summaryLabel.setText("Transfer " + qtyText + " " + sym + " from '"
                    + from.getName() + "' to '" + to.getName() + "' (internal platform transfer — DEMO)");
        } else {
            summaryLabel.setText("Transfer " + sym + " from '" + from.getName()
                    + "' to '" + to.getName() + "' (internal platform transfer — DEMO)");
        }
    }

    private List<AssetHolding> lastHoldings = List.of();

    private javafx.util.StringConverter<Wallet> walletConverter() {
        return new javafx.util.StringConverter<>() {
            @Override public String toString(Wallet w) {
                return w == null ? "" : w.getName() + (w.isDefault() ? " (default)" : "");
            }
            @Override public Wallet fromString(String s) { return null; }
        };
    }

    // ============================ HELPERS ==================================

    private void reloadDetail(long walletId) {
        Task<WalletDetail> task = new Task<>() {
            @Override
            protected WalletDetail call() {
                return walletService.getWalletDetail(walletId);
            }
        };
        task.setOnSucceeded(e -> {
            currentDetail = task.getValue();
            renderDetail(currentDetail);
        });
        new Thread(task, "wallet-detail-reload").start();
    }

    private Dialog<ButtonType> formDialog(String title) {
        Dialog<ButtonType> dlg = new Dialog<>();
        dlg.setTitle(title);
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dlg.getDialogPane().setStyle("-fx-background-color: #141416;");
        return dlg;
    }

    private javafx.scene.Node labeled(String label, javafx.scene.Node field) {
        VBox box = new VBox(4);
        Label l = new Label(label);
        l.getStyleClass().add("field-label");
        box.getChildren().addAll(l, field);
        return box;
    }

    private void runService(java.util.concurrent.Callable<Void> action, String successTitle,
                            String successMsg, Runnable onDone) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                action.call();
                return null;
            }
        };
        task.setOnSucceeded(e -> {
            if (successTitle != null) {
                showAlert(Alert.AlertType.INFORMATION, successTitle, successMsg);
            }
            if (onDone != null) Platform.runLater(onDone);
        });
        task.setOnFailed(e -> {
            Throwable c = task.getException();
            String msg = c != null && c.getMessage() != null ? c.getMessage() : "Operation failed";
            Platform.runLater(() -> showAlert(Alert.AlertType.ERROR, "Operation failed", msg));
        });
        new Thread(task, "wallet-op").start();
    }

    private void showAlert(Alert.AlertType type, String title, String msg) {
        Alert a = com.cryptovault.utils.DarkDialogs.alert(type);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }

    // ============================ FORMAT ===================================

    private String usd(BigDecimal v) {
        if (v == null) return "—";
        return USD.format(v);
    }

    private String fmtQty(BigDecimal v) {
        if (v == null) return "—";
        return PLAIN.format(v.stripTrailingZeros());
    }
}
