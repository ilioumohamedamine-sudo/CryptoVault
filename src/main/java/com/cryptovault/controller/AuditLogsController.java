package com.cryptovault.controller;

import com.cryptovault.model.AuditLog;
import com.cryptovault.security.Authorization;
import com.cryptovault.service.AdminService;
import com.cryptovault.service.impl.AdminServiceImpl;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.time.format.DateTimeFormatter;
import java.util.List;

public class AuditLogsController {

    @FXML private TableView<AuditLog> auditTable;
    @FXML private TableColumn<AuditLog, String> colTime;
    @FXML private TableColumn<AuditLog, String> colActor;
    @FXML private TableColumn<AuditLog, String> colAction;
    @FXML private TableColumn<AuditLog, String> colEntity;
    @FXML private TableColumn<AuditLog, String> colDetails;
    @FXML private TableColumn<AuditLog, String> colIp;
    @FXML private TextField searchField;

    private final AdminService adminService = new AdminServiceImpl();
    private ObservableList<AuditLog> all;
    private FilteredList<AuditLog> filtered;

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", java.util.Locale.US);

    @FXML
    public void initialize() {
        Authorization.requireAdmin();

        colTime.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getCreatedAt() != null
                        ? d.getValue().getCreatedAt().format(FMT) : "—"));
        colActor.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getActorUsername() != null ? d.getValue().getActorUsername() : "system"));
        colAction.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getAction()));
        colEntity.setCellValueFactory(d -> new SimpleStringProperty(
                (d.getValue().getEntityType() != null ? d.getValue().getEntityType() : "")
                        + (d.getValue().getEntityId() != null ? " #" + d.getValue().getEntityId() : "")));
        colDetails.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getDetailsJson() != null ? d.getValue().getDetailsJson() : "—"));
        colIp.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getIpAddress() != null ? d.getValue().getIpAddress() : "—"));
        auditTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        searchField.textProperty().addListener((o, a, b) -> applyFilter());
        reload();
    }

    private void reload() {
        List<AuditLog> rows = adminService.recentAuditLogs(300);
        all = FXCollections.observableArrayList(rows);
        filtered = new FilteredList<>(all, l -> true);
        auditTable.setItems(filtered);
        applyFilter();
    }

    private void applyFilter() {
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        filtered.setPredicate(l -> q.isEmpty()
                || (l.getAction() + " " + (l.getActorUsername() != null ? l.getActorUsername() : "")
                        + " " + (l.getEntityType() != null ? l.getEntityType() : ""))
                        .toLowerCase().contains(q));
    }

    @FXML
    private void onRefresh() {
        reload();
    }
}
