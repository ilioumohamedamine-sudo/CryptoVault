package com.cryptovault.controller;

import com.cryptovault.components.EmptyState;
import com.cryptovault.components.NotificationItem;
import com.cryptovault.dao.NotificationDAO;
import com.cryptovault.dao.impl.NotificationDAOImpl;
import com.cryptovault.model.Notification;
import com.cryptovault.security.SessionManager;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.layout.VBox;

import java.util.List;

public class NotificationsController {

    @FXML private VBox listContainer;
    @FXML private Button markAllBtn;

    private final NotificationDAO dao = new NotificationDAOImpl();

    @FXML
    public void initialize() {
        reload();
    }

    private void reload() {
        long userId = SessionManager.currentUser().getId();
        List<Notification> items = dao.findByUser(userId, 100);
        listContainer.getChildren().clear();

        if (items.isEmpty()) {
            listContainer.getChildren().add(new EmptyState(
                    "◌", "No notifications",
                    "Transaction confirmations, price alerts and account notices will appear here."));
            return;
        }

        for (Notification n : items) {
            NotificationItem row = new NotificationItem(n);
            row.setStyle("-fx-cursor: hand;");
            row.setOnMouseClicked(e -> {
                if (!n.isRead()) {
                    dao.markRead(n.getId(), userId);
                    reload();
                }
            });
            listContainer.getChildren().add(row);
        }
    }

    @FXML
    private void onMarkAllRead() {
        dao.markAllRead(SessionManager.currentUser().getId());
        reload();
    }
}
