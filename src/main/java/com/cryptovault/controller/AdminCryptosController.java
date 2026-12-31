package com.cryptovault.controller;

import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.security.Authorization;
import com.cryptovault.service.AdminService;
import com.cryptovault.service.impl.AdminServiceImpl;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.util.List;
import java.util.function.Function;

public class AdminCryptosController {

    @FXML private TableView<Cryptocurrency> cryptoTable;
    @FXML private TableColumn<Cryptocurrency, String> colSymbol;
    @FXML private TableColumn<Cryptocurrency, String> colName;
    @FXML private TableColumn<Cryptocurrency, String> colGecko;
    @FXML private TableColumn<Cryptocurrency, String> colFeatured;
    @FXML private TableColumn<Cryptocurrency, String> colStatus;
    @FXML private TableColumn<Cryptocurrency, Integer> colOrder;
    @FXML private TextField searchField;

    private final AdminService adminService = new AdminServiceImpl();
    private ObservableList<Cryptocurrency> all;
    private FilteredList<Cryptocurrency> filtered;

    @FXML
    public void initialize() {
        Authorization.requireAdmin();

        colSymbol.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getSymbol()));
        colName.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getName()));
        colGecko.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getGeckoId() != null ? d.getValue().getGeckoId() : "—"));
        colFeatured.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().isFeatured() ? "★ Featured" : "—"));
        colStatus.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().isActive() ? "ACTIVE" : "HIDDEN"));
        colOrder.setCellValueFactory(d -> new ReadOnlyObjectWrapper<>(d.getValue().getSortOrder()));
        cryptoTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        colFeatured.setCellFactory(c -> badgeCell(d ->
                d.isFeatured() ? "badge-purple" : "badge-neutral"));
        colStatus.setCellFactory(c -> badgeCell(d ->
                d.isActive() ? "badge-success" : "badge-danger"));

        searchField.textProperty().addListener((o, a, b) -> applyFilter());
        reload();
    }

    private TableCell<Cryptocurrency, String> badgeCell(Function<Cryptocurrency, String> styleFn) {
        return new TableCell<>() {
            private final Label badge = new Label();
            {
                badge.getStyleClass().add("badge");
            }
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || getTableRow() == null || getTableRow().getItem() == null) {
                    setGraphic(null);
                    return;
                }
                Cryptocurrency c = getTableRow().getItem();
                badge.setText(item);
                badge.getStyleClass().setAll("badge", styleFn.apply(c));
                setGraphic(badge);
            }
        };
    }

    private void reload() {
        List<Cryptocurrency> rows = adminService.listCryptocurrencies();
        all = FXCollections.observableArrayList(rows);
        filtered = new FilteredList<>(all, c -> true);
        cryptoTable.setItems(filtered);
        applyFilter();
    }

    private void applyFilter() {
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        filtered.setPredicate(c -> q.isEmpty()
                || (c.getSymbol() + " " + c.getName() + " " + (c.getGeckoId() != null ? c.getGeckoId() : ""))
                        .toLowerCase().contains(q));
    }

    @FXML
    private void onRefresh() {
        reload();
    }
}
