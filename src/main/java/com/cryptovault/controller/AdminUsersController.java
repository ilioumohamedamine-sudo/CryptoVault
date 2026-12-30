package com.cryptovault.controller;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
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

    private final UserDAO userDAO = new UserDAOImpl();
    private final AuditDAO auditDAO = new AuditDAOImpl();
    private ObservableList<User> allUsers;
    private FilteredList<User> filtered;

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm");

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

        colActions.setCellFactory(c -> new TableCell<>() {
            private final Button btn = new Button();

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
                    boolean suspended = user.getStatus() == UserStatus.SUSPENDED;
                    btn.setText(suspended ? "Activate" : "Suspend");
                    btn.getStyleClass().setAll(suspended ? "btn-secondary" : "btn-danger");
                    btn.setDisable(user.getRole() == Role.ADMIN); // can't suspend admins here
                    btn.setOnAction(e -> toggleStatus(user));
                    setGraphic(btn);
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
        List<User> users = userDAO.findAll();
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

    private void toggleStatus(User user) {
        UserStatus newStatus = user.getStatus() == UserStatus.SUSPENDED
                ? UserStatus.ACTIVE : UserStatus.SUSPENDED;
        userDAO.updateStatus(user.getId(), newStatus);

        User actor = SessionManager.currentUser();
        auditDAO.log(actor.getId(), actor.getUsername(),
                newStatus == UserStatus.SUSPENDED ? "USER_SUSPEND" : "USER_ACTIVATE",
                "USER", user.getId(), null, null);
        reload();
    }

    @FXML
    private void onRefresh() {
        reload();
    }
}
