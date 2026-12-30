package com.cryptovault.controller;

import com.cryptovault.components.EmptyState;
import com.cryptovault.components.NotificationItem;
import com.cryptovault.model.Notification;
import com.cryptovault.navigation.Navigable;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.service.NotificationService;
import com.cryptovault.service.impl.NotificationServiceImpl;
import javafx.animation.PauseTransition;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.List;

/**
 * Activity Center — filtered, searchable, paginated notification list.
 * All data access goes through {@link NotificationService}; the user id
 * is always derived from the session inside the service.
 */
public class NotificationsController implements Navigable {

    private static final int PAGE_SIZE = 20;

    @FXML private VBox listContainer;
    @FXML private Button markAllBtn;
    @FXML private ComboBox<String> categoryBox;
    @FXML private ComboBox<String> readStateBox;
    @FXML private TextField searchField;
    @FXML private Button prevBtn;
    @FXML private Button nextBtn;
    @FXML private Label pageLabel;
    @FXML private Label totalLabel;

    private final NotificationService service = new NotificationServiceImpl();
    private NavigationService navigation;

    private int page;          // 0-based
    private int total;
    private PauseTransition searchDebounce;

    @Override
    public void setNavigation(NavigationService navigation) {
        this.navigation = navigation;
    }

    @FXML
    public void initialize() {
        categoryBox.getItems().addAll("All", "Trading", "Wallet", "System", "Security");
        categoryBox.getSelectionModel().select("All");
        readStateBox.getItems().addAll("All", "Unread", "Read");
        readStateBox.getSelectionModel().select("All");

        categoryBox.setOnAction(e -> { page = 0; reload(); });
        readStateBox.setOnAction(e -> { page = 0; reload(); });
        searchField.setOnAction(e -> { page = 0; reload(); });
        searchDebounce = new PauseTransition(Duration.millis(300));
        searchDebounce.setOnFinished(e -> { page = 0; reload(); });
        searchField.textProperty().addListener((obs, old, val) -> searchDebounce.playFromStart());

        reload();
    }

    private void reload() {
        String category = categoryBox.getValue();
        String readState = readStateBox.getValue();
        String query = searchField.getText();
        try {
            List<Notification> items =
                    service.list(category, readState, query, page * PAGE_SIZE, PAGE_SIZE);
            total = service.count(category, readState, query);
            render(items);
        } catch (RuntimeException e) {
            listContainer.getChildren().clear();
            listContainer.getChildren().add(new EmptyState(
                    "⚠", "Couldn't load notifications",
                    "Something went wrong while loading your activity. Try again."));
            total = 0;
            updatePager();
        }
    }

    private void render(List<Notification> items) {
        listContainer.getChildren().clear();
        if (items.isEmpty()) {
            boolean filtered = !"All".equals(categoryBox.getValue())
                    || !"All".equals(readStateBox.getValue())
                    || (searchField.getText() != null && !searchField.getText().isBlank());
            listContainer.getChildren().add(new EmptyState(
                    "◌",
                    filtered ? "No matching notifications" : "No notifications yet",
                    filtered
                            ? "Try a different filter or search term."
                            : "Trades, transfers, goals and account notices will appear here."));
        } else {
            for (Notification n : items) {
                NotificationItem row = new NotificationItem(n);
                row.setStyle("-fx-cursor: hand;");
                row.setOnMouseClicked(e -> onNotificationClicked(n));
                listContainer.getChildren().add(row);
            }
        }
        updatePager();
    }

    private void onNotificationClicked(Notification n) {
        if (!n.isRead()) {
            service.markRead(n.getId()); // fires NotificationEvents → badge refresh
        }
        NavigationService.Page target = service.resolveTarget(n);
        if (target != null && navigation != null) {
            navigation.navigate(target);
        } else {
            reload(); // reflect read state even without navigation
        }
    }

    @FXML
    private void onMarkAllRead() {
        service.markAllRead();
        reload();
    }

    @FXML
    private void onPrevPage() {
        if (page > 0) { page--; reload(); }
    }

    @FXML
    private void onNextPage() {
        if ((page + 1) * PAGE_SIZE < total) { page++; reload(); }
    }

    private void updatePager() {
        int pages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.min(page, pages - 1);
        pageLabel.setText("Page " + (page + 1) + " of " + pages);
        totalLabel.setText(total + " notification" + (total == 1 ? "" : "s"));
        prevBtn.setDisable(page == 0);
        nextBtn.setDisable((page + 1) * PAGE_SIZE >= total);
    }
}
