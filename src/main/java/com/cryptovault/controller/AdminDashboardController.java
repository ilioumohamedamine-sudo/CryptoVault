package com.cryptovault.controller;

import com.cryptovault.components.StatCard;
import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.StatsDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.StatsDAOImpl;
import com.cryptovault.model.AuditLog;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;

import java.time.format.DateTimeFormatter;
import java.util.List;

public class AdminDashboardController implements Navigable {

    @FXML private HBox statsRow;
    @FXML private Label recentAudit;

    private final StatsDAO statsDAO = new StatsDAOImpl();
    private final AuditDAO auditDAO = new AuditDAOImpl();
    private NavigationService navigation;

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        addStat("Registered users", statsDAO.countUsers(), "#22D3EE");
        addStat("Active wallets", statsDAO.countWallets(), "#8B5CF6");
        addStat("Transactions", statsDAO.countTransactions(), "#10B981");
        addStat("Listed cryptos", statsDAO.countCryptocurrencies(), "#F59E0B");

        List<AuditLog> recent = auditDAO.findRecent(5);
        if (recent.isEmpty()) {
            recentAudit.setText("No audit events recorded yet.");
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d HH:mm");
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
        card.setValue(String.format("%,d", value));
        card.setAccent(color);
        statsRow.getChildren().add(card);
        HBox.setHgrow(card, javafx.scene.layout.Priority.ALWAYS);
    }

    @FXML private void goUsers() { navigation.navigate(NavigationService.Page.ADMIN_USERS); }
    @FXML private void goCryptos() { navigation.navigate(NavigationService.Page.ADMIN_CRYPTOS); }
    @FXML private void goAudit() { navigation.navigate(NavigationService.Page.ADMIN_AUDIT); }
}
