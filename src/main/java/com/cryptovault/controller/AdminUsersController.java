package com.cryptovault.controller;

import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.AdminService;
import com.cryptovault.service.impl.AdminServiceImpl;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Admin user management. Authorization is enforced both by
 * NavigationService (route guard) and here at the controller boundary.
 */
public class AdminUsersController {

    @FXML private TableView<User> usersTable;
    @FXML private TableColumn<User, Long> colId;
    @FXML private TableColumn<User, String> colUsername;
    @FXML private TableColumn<User, String> colName;
    @FXML private TableColumn<User, String> colEmail;
    @FXML private TableColumn<User, String> colRole;
    @FXML private TableColumn<User, String> colStatus;
    @FXML private TableColumn<User, String> colLastLogin;
    @FXML private TableColumn<User, User> colActions;
    @FXML private TextField searchField;
    @FXML private Button refreshBtn;

    private final AdminService adminService = new AdminServiceImpl();
    private ObservableList<User> allUsers;
    private FilteredList<User> filtered;

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm", java.util.Locale.US);

    @FXML
    public void initialize() {
        Authorization.requireAdmin(); // defense in depth

        colId.setCellValueFactory(d -> new ReadOnlyObjectWrapper<>(d.getValue().getId()));
        colUsername.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getUsername()));
        colName.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getFullName()));
        colEmail.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getEmail()));
        colRole.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getRole().name()));
        colStatus.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getStatus().name()));
        colLastLogin.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getLastLoginAt() != null
                        ? d.getValue().getLastLoginAt().format(FMT) : "—"));

        colRole.setCellFactory(c -> badgeCell(d -> "badge-info"));
        colStatus.setCellFactory(c -> badgeCell(d ->
                d.getStatus() == UserStatus.ACTIVE ? "badge-success" : "badge-danger"));
        usersTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);

        colActions.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(User user, boolean empty) {
                super.updateItem(user, empty);
                if (empty || user == null) {
                    setGraphic(null);
                    return;
                }
                boolean self = SessionManager.currentUser().getId() == user.getId();
                if (self) {
                    setGraphic(new Label("—"));
                } else {
                    javafx.scene.control.MenuButton menu = new javafx.scene.control.MenuButton("Actions");
                    menu.getStyleClass().add("btn-secondary");
                    menu.setStyle("-fx-padding: 4 10; -fx-font-size: 11px;");

                    javafx.scene.control.MenuItem statusItem = new javafx.scene.control.MenuItem(
                            user.getStatus() == UserStatus.SUSPENDED ? "Activate" : "Suspend");
                    statusItem.setDisable(user.getRole() == Role.ADMIN);
                    statusItem.setOnAction(e -> toggleStatus(user));

                    javafx.scene.control.MenuItem renameItem = new javafx.scene.control.MenuItem("Edit name");
                    renameItem.setDisable(user.getRole() == Role.ADMIN);
                    renameItem.setOnAction(e -> editName(user));

                    javafx.scene.control.MenuItem resetItem = new javafx.scene.control.MenuItem("Reset password");
                    resetItem.setDisable(user.getRole() == Role.ADMIN);
                    resetItem.setOnAction(e -> resetPassword(user));

                    menu.getItems().addAll(statusItem, renameItem, resetItem);
                    setGraphic(menu);
                }
            }
        });

        searchField.textProperty().addListener((o, a, b) -> applyFilter());

        reload();
    }

    private TableCell<User, String> badgeCell(java.util.function.Function<User, String> styleFn) {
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
                User u = getTableRow().getItem();
                badge.setText(item);
                badge.getStyleClass().setAll("badge", styleFn.apply(u));
                setGraphic(badge);
            }
        };
    }

    private void reload() {
        List<User> users = adminService.listUsers();
        allUsers = FXCollections.observableArrayList(users);
        filtered = new FilteredList<>(allUsers, u -> true);
        filtered.setPredicate(u -> {
            String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
            if (q.isEmpty()) return true;
            return (u.getUsername() + " " + u.getFullName() + " " + u.getEmail())
                    .toLowerCase().contains(q);
        });
        usersTable.setItems(filtered);
    }

    private void applyFilter() {
        if (filtered != null) {
            String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
            filtered.setPredicate(u -> q.isEmpty()
                    || (u.getUsername() + " " + u.getFullName() + " " + u.getEmail())
                            .toLowerCase().contains(q));
        }
    }

    private void editName(User user) {
        javafx.scene.control.TextInputDialog dlg = com.cryptovault.utils.DarkDialogs.input(
                "Edit user", "Display name for " + user.getUsername() + " — Full name:",
                user.getFullName());
        dlg.showAndWait().ifPresent(name -> {
            try {
                adminService.updateUserFullName(user.getId(), name);
            } catch (RuntimeException ex) {
                showAlert("Error", ex.getMessage());
            }
            reload();
        });
    }

    private void resetPassword(User user) {
        javafx.scene.control.Alert confirm = com.cryptovault.utils.DarkDialogs.alert(
                javafx.scene.control.Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Reset password");
        confirm.setHeaderText("Reset password for " + user.getUsername() + "?");
        confirm.setContentText("A temporary password will be generated and shown once. "
                + "The user will be notified.");
        confirm.showAndWait().filter(r -> r == javafx.scene.control.ButtonType.OK)
                .ifPresent(r -> {
                    try {
                        String temp = adminService.resetUserPassword(user.getId());
                        javafx.scene.control.Alert info = com.cryptovault.utils.DarkDialogs.alert(
                                javafx.scene.control.Alert.AlertType.INFORMATION);
                        info.setTitle("Temporary password");
                        info.setHeaderText("Share this with " + user.getUsername());
                        info.setContentText(temp);
                        info.showAndWait();
                    } catch (RuntimeException ex) {
                        showAlert("Error", ex.getMessage());
                    }
                    reload();
                });
    }

    private static void showAlert(String title, String msg) {
        javafx.scene.control.Alert a = com.cryptovault.utils.DarkDialogs.alert(
                javafx.scene.control.Alert.AlertType.ERROR);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }

    private void toggleStatus(User user) {
        UserStatus newStatus = user.getStatus() == UserStatus.SUSPENDED
                ? UserStatus.ACTIVE : UserStatus.SUSPENDED;
        // Status change + audit entry commit in one transaction inside the
        // service — an audit failure rolls the status change back too.
        adminService.setUserStatus(user.getId(), newStatus);
        reload();
    }

    @FXML
    private void onRefresh() {
        reload();
    }

    /** Export the currently filtered user list to CSV. */
    @FXML
    private void onExport() {
        javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle("Export users");
        fc.setInitialFileName("cryptovault-users-" + java.time.LocalDate.now() + ".csv");
        fc.getExtensionFilters().add(
                new javafx.stage.FileChooser.ExtensionFilter("CSV files", "*.csv"));
        java.io.File file = fc.showSaveDialog(usersTable.getScene().getWindow());
        if (file == null) return;
        try (java.io.PrintWriter w = new java.io.PrintWriter(
                new java.io.OutputStreamWriter(new java.io.FileOutputStream(file),
                        java.nio.charset.StandardCharsets.UTF_8))) {
            w.println("id,username,full_name,email,role,status,last_login");
            java.time.format.DateTimeFormatter fmt =
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            for (User u : usersTable.getItems()) {
                w.println(csv(String.valueOf(u.getId())) + ","
                        + csv(u.getUsername()) + ","
                        + csv(u.getFullName()) + ","
                        + csv(u.getEmail()) + ","
                        + csv(u.getRole() != null ? u.getRole().name() : "") + ","
                        + csv(u.getStatus() != null ? u.getStatus().name() : "") + ","
                        + csv(u.getLastLoginAt() != null
                                ? u.getLastLoginAt().format(fmt) : ""));
            }
        } catch (java.io.IOException ex) {
            showAlert("Export failed", ex.getMessage());
        }
    }

    private static String csv(String v) {
        return v == null ? "" : "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
