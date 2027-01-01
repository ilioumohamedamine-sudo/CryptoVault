package com.cryptovault.controller;

import com.cryptovault.components.StatCard;
import com.cryptovault.model.AdminStats;
import com.cryptovault.model.AuditLog;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.AdminService;
import com.cryptovault.service.impl.AdminServiceImpl;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public class AdminDashboardController implements Navigable {

    @FXML private HBox statsRow;
    @FXML private VBox recentAuditBox;

    private final AdminService adminService = new AdminServiceImpl();
    private NavigationService navigation;

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        AdminStats stats = adminService.dashboardStats();
        addStat("Registered users", stats.users(), "#E8C88F");
        addStat("Active wallets", stats.wallets(), "#D4AF6A");
        addStat("Transactions", stats.transactions(), "#5FBF8F");
        addStat("Listed cryptos", stats.cryptocurrencies(), "#E5B04E");

        List<AuditLog> recent = adminService.recentAuditLogs(6);
        recentAuditBox.getChildren().clear();
        if (recent.isEmpty()) {
            Label empty = new Label("No audit events recorded yet.");
            empty.setStyle("-fx-text-fill: #9C968B; -fx-font-size: 12px;");
            recentAuditBox.getChildren().add(empty);
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d HH:mm",
                    Locale.US);
            for (AuditLog l : recent) {
                recentAuditBox.getChildren().add(auditRow(l, fmt));
            }
        }
    }

    /** One structured audit row: timestamp · action badge · actor · entity. */
    private HBox auditRow(AuditLog l, DateTimeFormatter fmt) {
        Label time = new Label(l.getCreatedAt() != null
                ? l.getCreatedAt().format(fmt) : "—");
        time.setStyle("-fx-text-fill: #8B8577; -fx-font-size: 11px; -fx-font-family: monospace;");
        time.setMinWidth(90);
        time.setMaxWidth(90);

        Label action = new Label(l.getAction());
        action.getStyleClass().addAll("badge", actionBadge(l.getAction()));

        Label actor = new Label((l.getActorUsername() != null
                ? l.getActorUsername() : "system")
                + (l.getEntityType() != null ? "  ·  " + l.getEntityType() : ""));
        actor.setStyle("-fx-text-fill: #EFE9DD; -fx-font-size: 12px;");

        HBox row = new HBox(10, time, action, actor);
        row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(actor, Priority.ALWAYS);
        return row;
    }

    private static String actionBadge(String action) {
        if (action == null) return "badge-neutral";
        return switch (action) {
            case "LOGIN_FAILED", "LOGIN_SUSPENDED", "USER_SUSPEND" -> "badge-danger";
            case "USER_ACTIVATE", "LOGIN_SUCCESS", "LOGOUT", "TRADE_BUY",
                 "TRADE_SELL", "TRADE_SWAP", "WALLET_CREATE", "WALLET_TRANSFER" -> "badge-success";
            case "USER_REGISTER", "PASSWORD_CHANGE", "WALLET_DELETE",
                 "WALLET_RENAME", "WALLET_SET_DEFAULT" -> "badge-info";
            default -> "badge-neutral";
        };
    }

    private void addStat(String title, long value, String color) {
        StatCard card = new StatCard(title);
        card.setValue(String.format(Locale.US, "%,d", value));
        card.setAccent(color);
        statsRow.getChildren().add(card);
        HBox.setHgrow(card, javafx.scene.layout.Priority.ALWAYS);
    }

    @FXML private void goUsers() { navigation.navigate(NavigationService.Page.ADMIN_USERS); }
    @FXML private void goCryptos() { navigation.navigate(NavigationService.Page.ADMIN_CRYPTOS); }
    @FXML private void goAudit() { navigation.navigate(NavigationService.Page.ADMIN_AUDIT); }
}
