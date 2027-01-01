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
    @FXML private javafx.scene.control.ComboBox<String> actionBox;
    @FXML private javafx.scene.control.ComboBox<String> actorBox;
    @FXML private javafx.scene.control.DatePicker fromDate;
    @FXML private javafx.scene.control.DatePicker toDate;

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
                formatDetails(d.getValue().getDetailsJson())));
        colIp.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getIpAddress() != null ? d.getValue().getIpAddress() : "—"));
        auditTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        searchField.textProperty().addListener((o, a, b) -> applyFilter());
        actionBox.setOnAction(e -> applyFilter());
        actorBox.setOnAction(e -> applyFilter());
        fromDate.valueProperty().addListener((o, a, b) -> applyFilter());
        toDate.valueProperty().addListener((o, a, b) -> applyFilter());
        reload();

        // Dev hook: -Dcryptovault.audit.action=TRADE_BUY preselects the
        // action filter (requires -Dcryptovault.dev=true).
        if (com.cryptovault.utils.DevMode.isEnabled()) {
            String preset = System.getProperty("cryptovault.audit.action");
            if (preset != null && actionBox.getItems().contains(preset)) {
                actionBox.getSelectionModel().select(preset);
                applyFilter();
            }
        }
    }

    private void reload() {
        List<AuditLog> rows = adminService.recentAuditLogs(300);
        all = FXCollections.observableArrayList(rows);
        populateFilterOptions(rows);
        filtered = new FilteredList<>(all, l -> true);
        auditTable.setItems(filtered);
        applyFilter();
    }

    /** Fill action/actor dropdowns from the loaded rows ("All" first). */
    private void populateFilterOptions(List<AuditLog> rows) {
        if (actionBox.getItems().isEmpty()) {
            actionBox.getItems().add("All");
            rows.stream().map(AuditLog::getAction).filter(a -> a != null)
                    .distinct().sorted().forEach(actionBox.getItems()::add);
            actionBox.getSelectionModel().select("All");
        }
        if (actorBox.getItems().isEmpty()) {
            actorBox.getItems().add("All");
            rows.stream().map(AuditLog::getActorUsername).filter(a -> a != null)
                    .distinct().sorted().forEach(actorBox.getItems()::add);
            actorBox.getSelectionModel().select("All");
        }
    }

    /** Render details_json as readable "key: value" pairs instead of raw JSON. */
    private static String formatDetails(String json) {
        if (json == null || json.isBlank()) return "—";
        try {
            com.google.gson.JsonObject o =
                    com.google.gson.JsonParser.parseString(json).getAsJsonObject();
            StringBuilder sb = new StringBuilder();
            for (var e : o.entrySet()) {
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(e.getKey()).append(": ").append(e.getValue().getAsString());
            }
            return sb.length() > 0 ? sb.toString() : "—";
        } catch (RuntimeException ex) {
            return json;
        }
    }

    private void applyFilter() {
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        String action = actionBox.getValue();
        String actor = actorBox.getValue();
        java.time.LocalDate from = fromDate.getValue();
        java.time.LocalDate to = toDate.getValue();
        filtered.setPredicate(l -> {
            if (q.isEmpty() == false
                    && !(l.getAction() + " " + (l.getActorUsername() != null ? l.getActorUsername() : "")
                            + " " + (l.getEntityType() != null ? l.getEntityType() : ""))
                            .toLowerCase().contains(q)) {
                return false;
            }
            if (action != null && !"All".equals(action) && !action.equals(l.getAction())) {
                return false;
            }
            if (actor != null && !"All".equals(actor)
                    && !actor.equals(l.getActorUsername())) {
                return false;
            }
            if (l.getCreatedAt() != null) {
                java.time.LocalDate d = l.getCreatedAt().toLocalDate();
                if (from != null && d.isBefore(from)) return false;
                if (to != null && d.isAfter(to)) return false;
            }
            return true;
        });
    }

    @FXML
    private void onRefresh() {
        reload();
    }

    /** Export the currently filtered audit rows to a CSV file. */
    @FXML
    private void onExport() {
        javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle("Export audit logs");
        fc.setInitialFileName("cryptovault-audit-" + java.time.LocalDate.now() + ".csv");
        fc.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("CSV files", "*.csv"));
        java.io.File file = fc.showSaveDialog(auditTable.getScene().getWindow());
        if (file == null) return;
        try (java.io.PrintWriter w = new java.io.PrintWriter(
                new java.io.OutputStreamWriter(new java.io.FileOutputStream(file),
                        java.nio.charset.StandardCharsets.UTF_8))) {
            w.println("timestamp,actor,action,entity,details,ip");
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss",
                    java.util.Locale.US);
            for (AuditLog l : filtered) {
                w.println(csv(l.getCreatedAt() != null ? l.getCreatedAt().format(fmt) : "") + ","
                        + csv(l.getActorUsername()) + ","
                        + csv(l.getAction()) + ","
                        + csv(l.getEntityType()
                                + (l.getEntityId() != null ? "#" + l.getEntityId() : "")) + ","
                        + csv(l.getDetailsJson()) + ","
                        + csv(l.getIpAddress()));
            }
        } catch (java.io.IOException ex) {
            javafx.scene.control.Alert a = com.cryptovault.utils.DarkDialogs.alert(
                    javafx.scene.control.Alert.AlertType.ERROR);
            a.setTitle("Export failed");
            a.setHeaderText(null);
            a.setContentText(ex.getMessage());
            a.showAndWait();
        }
    }

    private static String csv(String v) {
        if (v == null) return "";
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
