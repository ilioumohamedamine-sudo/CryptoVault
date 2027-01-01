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

import java.time.format.DateTimeFormatter;
import java.util.List;

public class AdminDashboardController implements Navigable {

    @FXML private HBox statsRow;
    @FXML private Label recentAudit;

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

        List<AuditLog> recent = adminService.recentAuditLogs(5);
        if (recent.isEmpty()) {
            recentAudit.setText("No audit events recorded yet.");
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d HH:mm",
                    java.util.Locale.US);
            StringBuilder sb = new StringBuilder();
            for (AuditLog l : recent) {
                sb.append("• ").append(l.getAction())
                  .append(" — ").append(l.getActorUsername() != null ? l.getActorUsername() : "system")
                  .append(" · ").append(l.getCreatedAt() != null ? l.getCreatedAt().format(fmt) : "")
                  .append("\n");
            }
            recentAudit.setText(sb.toString().trim());
        }
    }

    private void addStat(String title, long value, String color) {
        StatCard card = new StatCard(title);
        card.setValue(String.format(java.util.Locale.US, "%,d", value));
        card.setAccent(color);
        statsRow.getChildren().add(card);
        HBox.setHgrow(card, javafx.scene.layout.Priority.ALWAYS);
    }

    @FXML private void goUsers() { navigation.navigate(NavigationService.Page.ADMIN_USERS); }
    @FXML private void goCryptos() { navigation.navigate(NavigationService.Page.ADMIN_CRYPTOS); }
    @FXML private void goAudit() { navigation.navigate(NavigationService.Page.ADMIN_AUDIT); }
}
