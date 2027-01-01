package com.cryptovault.controller;

import com.cryptovault.components.SidebarItem;
import com.cryptovault.model.Notification;
import com.cryptovault.model.User;
import com.cryptovault.navigation.NavigationService;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.AuthService;
import com.cryptovault.service.NotificationEvents;
import com.cryptovault.service.NotificationService;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.NotificationServiceImpl;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Application shell: sidebar navigation, header, notification panel,
 * user menu. All page switching goes through {@link NavigationService}
 * which enforces role-based authorization.
 */
public class MainController {

    @FXML private VBox sidebar;
    @FXML private Button collapseBtn;
    @FXML private Label sidebarLogoText;
    @FXML private VBox navContainer;
    @FXML private Label pageTitle;
    @FXML private Label pageBreadcrumb;
    @FXML private StackPane pageHost;
    @FXML private TextField globalSearch;
    @FXML private Button notifButton;
    @FXML private Label notifBadge;
    @FXML private HBox userChip;
    @FXML private Label userAvatar;
    @FXML private Label userName;
    @FXML private HBox tickerBox;
    @FXML private Label userRole;

    private final AuthService authService = new AuthServiceImpl();
    private final NotificationService notificationService = new NotificationServiceImpl();
    private NavigationService navigationService;
    private User currentUser;
    private boolean sidebarCollapsed;

    /**
     * Badge subscription to {@link NotificationEvents}. Registered on
     * initialize, unregistered on logout — a re-login creates a fresh
     * MainController with its own subscription, so stale controllers can
     * never accumulate listeners.
     */
    private final NotificationBadgeSubscription badgeSubscription =
            new NotificationBadgeSubscription(() -> {
                if (currentUser != null) refreshNotifBadge();
            });

    private final Map<NavigationService.Page, SidebarItem> navItems = new HashMap<>();

    @FXML
    public void initialize() {
        if (!SessionManager.isAuthenticated()) {
            Platform.runLater(this::goToLogin);
            return;
        }
        currentUser = SessionManager.currentUser();

        userAvatar.setText(displayAvatar(currentUser));
        userName.setText(currentUser.getFullName());
        userRole.setText(currentUser.getRole().name());

        navigationService = new NavigationService(pageHost);
        navigationService.setNavigationListener(this::onNavigated);

        buildSidebar();
        wireHeader();
        startTicker();
        refreshNotifBadge();
        badgeSubscription.register();

        // Land on the role-appropriate home page (or dev-specified page).
        NavigationService.Page home = currentUser.getRole() == com.cryptovault.model.Role.ADMIN
                ? NavigationService.Page.ADMIN_DASHBOARD
                : NavigationService.Page.HOME;
        String devPage = com.cryptovault.utils.DevMode.isEnabled()
                ? System.getProperty("cryptovault.page", "") : "";
        if (!devPage.isBlank()) {
            for (NavigationService.Page p : NavigationService.Page.values()) {
                if (p.file.equals(devPage)) { home = p; break; }
            }
        }
        navigationService.navigate(home);
    }

    // ============================ SIDEBAR ================================

    private void buildSidebar() {
        navContainer.getChildren().clear();
        navItems.clear();

        boolean admin = currentUser.getRole() == com.cryptovault.model.Role.ADMIN;

        if (admin) {
            addSectionLabel("ADMINISTRATION");
        } else {
            addSectionLabel("MENU");
        }

        for (NavigationService.Page page : NavigationService.Page.forRole(currentUser.getRole())) {
            if (page == NavigationService.Page.SETTINGS && admin) continue; // admin gets it below
            SidebarItem item = new SidebarItem(page.icon, page.label);
            item.setOnAction(e -> navigationService.navigate(page));
            navContainer.getChildren().add(item);
            navItems.put(page, item);
        }

        if (admin) {
            addSectionLabel("ACCOUNT");
            SidebarItem settings = new SidebarItem("⚙", "Settings");
            settings.setOnAction(e -> navigationService.navigate(NavigationService.Page.SETTINGS));
            navContainer.getChildren().add(settings);
            navItems.put(NavigationService.Page.SETTINGS, settings);
        }
    }

    private void addSectionLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("sidebar-section-label");
        label.setPadding(new Insets(14, 4, 4, 4));
        navContainer.getChildren().add(label);
    }

    private void onNavigated(NavigationService.Page page) {
        currentPage = page;
        pageTitle.setText(page.title);
        pageBreadcrumb.setText(page.breadcrumb);
        navItems.forEach((p, item) -> item.setActive(p == page));
    }

    private boolean isAdmin() {
        return currentUser != null
                && currentUser.getRole() == com.cryptovault.model.Role.ADMIN;
    }

    // ======================== GLOBAL SEARCH (Ctrl+K) =====================

    private NavigationService.Page currentPage;
    private Popup searchPopup;
    private List<com.cryptovault.search.GlobalSearch.Result> lastResults = List.of();
    private javafx.animation.PauseTransition searchDebounce;

    private void onGlobalKey(javafx.scene.input.KeyEvent e) {
        boolean ctrl = e.isControlDown() || e.isMetaDown();
        if (ctrl && e.getCode() == javafx.scene.input.KeyCode.K) {
            e.consume();
            globalSearch.requestFocus();
            globalSearch.selectAll();
        } else if (ctrl && e.getCode() == javafx.scene.input.KeyCode.R) {
            e.consume();
            if (currentPage != null) navigationService.navigate(currentPage);
        } else if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
            if (searchPopup != null && searchPopup.isShowing()) {
                e.consume();
                searchPopup.hide();
            }
        }
    }

    private void scheduleSearch() {
        if (searchDebounce == null) {
            searchDebounce = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(200));
            searchDebounce.setOnFinished(ev -> runSearch());
        }
        searchDebounce.playFromStart();
    }

    private void runSearch() {
        String q = globalSearch.getText();
        if (q == null || q.isBlank()) {
            hideSearchPopup();
            return;
        }
        // Page matches are instant; asset/user lookups may hit the network
        // or DB, so they run off the FX thread.
        List<com.cryptovault.search.GlobalSearch.Result> pageResults =
                com.cryptovault.search.GlobalSearch.matchPages(q, currentUser.getRole());
        javafx.concurrent.Task<List<com.cryptovault.search.GlobalSearch.Result>> task =
                new javafx.concurrent.Task<>() {
                    @Override protected List<com.cryptovault.search.GlobalSearch.Result> call() {
                        List<com.cryptovault.search.GlobalSearch.Result> out =
                                new java.util.ArrayList<>(pageResults);
                        out.addAll(com.cryptovault.search.GlobalSearch.matchCoins(q, marketCoins()));
                        if (isAdmin()) {
                            out.addAll(com.cryptovault.search.GlobalSearch.matchUsers(q, adminUsers()));
                        }
                        return out;
                    }
                };
        task.setOnSucceeded(e -> {
            // Ignore stale results if the query changed meanwhile.
            if (!q.equals(globalSearch.getText())) return;
            List<com.cryptovault.search.GlobalSearch.Result> results = task.getValue();
            lastResults = results;
            if (results.isEmpty()) {
                showSearchPopup(List.of(new com.cryptovault.search.GlobalSearch.Result(
                        com.cryptovault.search.GlobalSearch.Kind.PAGE, null, null, null,
                        "No results for \"" + q.trim() + "\"", null)));
                return;
            }
            showSearchPopup(results.subList(0, Math.min(results.size(), 15)));
        });
        new Thread(task, "global-search").start();
    }

    private List<com.cryptovault.model.CoinMarketData> marketCoinsCache;
    private List<com.cryptovault.model.CoinMarketData> marketCoins() {
        if (marketCoinsCache == null) {
            try {
                marketCoinsCache = new com.cryptovault.service.impl.MarketServiceImpl()
                        .getMarketOverview().coins();
            } catch (RuntimeException ex) {
                marketCoinsCache = List.of();
            }
        }
        return marketCoinsCache;
    }

    private List<User> adminUsersCache;
    private List<User> adminUsers() {
        if (adminUsersCache == null) {
            try {
                adminUsersCache = new com.cryptovault.service.impl.AdminServiceImpl()
                        .listUsers();
            } catch (RuntimeException ex) {
                adminUsersCache = List.of();
            }
        }
        return adminUsersCache;
    }

    private void showSearchPopup(List<com.cryptovault.search.GlobalSearch.Result> results) {
        VBox box = new VBox(0);
        box.setPrefWidth(380);
        box.setMaxHeight(380);
        box.setStyle("-fx-background-color: #141416; -fx-background-radius: 12; "
                + "-fx-border-color: #2C2A26; -fx-border-radius: 12; -fx-border-width: 1; "
                + "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.6), 24, 0, 0, 10);");
        String lastSection = null;
        for (var r : results) {
            String section = switch (r.kind()) {
                case PAGE -> "PAGES";
                case COIN -> "ASSETS";
                case USER -> "USERS";
            };
            if (!section.equals(lastSection)) {
                Label h = new Label(section);
                h.setStyle("-fx-text-fill: #B5AA8D; -fx-font-size: 9px; -fx-font-weight: bold; "
                        + "-fx-padding: 10 14 4 14; -fx-letter-spacing: 1.2px;");
                box.getChildren().add(h);
                lastSection = section;
            }
            if (r.page() == null && r.symbolOrGeckoId() == null && r.user() == null) {
                Label none = new Label(r.title());
                none.setStyle("-fx-text-fill: #9C968B; -fx-font-size: 12px; -fx-padding: 8 14 10 14;");
                box.getChildren().add(none);
                continue;
            }
            Button row = new Button();
            row.setMaxWidth(Double.MAX_VALUE);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setStyle("-fx-background-color: transparent; -fx-background-radius: 6; "
                    + "-fx-padding: 7 14; -fx-cursor: hand;");
            row.setText(r.title() + (r.subtitle() != null && !r.subtitle().isBlank()
                    ? "   ·   " + r.subtitle() : ""));
            row.setStyle(row.getStyle() + " -fx-text-fill: #EFE9DD; -fx-font-size: 12px;");
            row.setOnAction(ev -> { hideSearchPopup(); activateResult(r); });
            row.setOnMouseEntered(ev -> row.setStyle(row.getStyle()
                    .replace("transparent", "#201D19")));
            row.setOnMouseExited(ev -> row.setStyle(row.getStyle()
                    .replace("#201D19", "transparent")));
            box.getChildren().add(row);
        }

        if (searchPopup != null && searchPopup.isShowing()) searchPopup.hide();
        searchPopup = new Popup();
        searchPopup.setAutoHide(true);
        searchPopup.getContent().add(box);
        searchPopup.show(globalSearch.getScene().getWindow(),
                globalSearch.localToScreen(0, globalSearch.getHeight() + 6).getX(),
                globalSearch.localToScreen(0, globalSearch.getHeight() + 6).getY());
    }

    private void hideSearchPopup() {
        if (searchPopup != null && searchPopup.isShowing()) searchPopup.hide();
    }

    private void activateFirstResult() {
        if (!lastResults.isEmpty()) {
            hideSearchPopup();
            activateResult(lastResults.get(0));
        }
    }

    private void activateResult(com.cryptovault.search.GlobalSearch.Result r) {
        globalSearch.clear();
        switch (r.kind()) {
            case PAGE -> navigationService.navigate(r.page());
            case COIN -> navigationService.navigateToCoin(r.symbolOrGeckoId());
            case USER -> navigationService.navigate(NavigationService.Page.ADMIN_USERS);
        }
    }

    @FXML
    private void onToggleSidebar() {
        sidebarCollapsed = !sidebarCollapsed;
        sidebar.setPrefWidth(sidebarCollapsed ? 68 : 230);
        sidebar.setMinWidth(sidebarCollapsed ? 68 : 230);
        sidebarLogoText.setVisible(!sidebarCollapsed);
        sidebarLogoText.setManaged(!sidebarCollapsed);
        navItems.values().forEach(i -> i.setCollapsed(sidebarCollapsed));
        // Hide section labels when collapsed
        for (var node : navContainer.getChildren()) {
            if (node instanceof Label l && "sidebar-section-label".equals(l.getStyleClass().stream().findFirst().orElse(""))) {
                l.setVisible(!sidebarCollapsed);
                l.setManaged(!sidebarCollapsed);
            }
        }
        collapseBtn.setText(sidebarCollapsed ? "»" : "«");
    }

    // ============================ HEADER =================================

    private void wireHeader() {
        globalSearch.setPromptText("Search pages, assets" + (isAdmin() ? ", users" : "") + "…  (Ctrl+K)");
        globalSearch.textProperty().addListener((o, a, b) -> scheduleSearch());
        globalSearch.setOnAction(e -> activateFirstResult());

        // Keyboard shortcuts once the scene is available.
        globalSearch.sceneProperty().addListener((o, a, scene) -> {
            if (scene != null) scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,
                    this::onGlobalKey);
        });

        notifButton.setOnAction(e -> toggleNotificationPanel());
        userChip.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY) toggleUserMenu();
        });
    }

    // ======================== NOTIFICATIONS ==============================

    private Popup notifPopup;

    private void toggleNotificationPanel() {
        if (notifPopup != null && notifPopup.isShowing()) {
            notifPopup.hide();
            return;
        }
        refreshNotifBadge();

        VBox panel = new VBox(0);
        panel.setPrefWidth(360);
        panel.setMaxHeight(420);
        panel.getStyleClass().add("card");
        panel.setStyle("-fx-background-color: #141416; -fx-background-radius: 14; -fx-border-color: #2C2A26; -fx-border-radius: 14; -fx-border-width: 1; -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.6), 24, 0, 0, 10);");

        HBox header = new HBox(8);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(14, 14, 10, 14));
        Label title = new Label("Notifications");
        title.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button markAll = new Button("Mark all read");
        markAll.getStyleClass().add("btn-link");
        markAll.setOnAction(ev -> {
            notificationService.markAllRead();
            refreshPanelAndBadge();
        });
        header.getChildren().addAll(title, spacer, markAll);
        panel.getChildren().add(header);

        List<Notification> items = notificationService.list(null, null, null, 0, 20);
        if (items.isEmpty()) {
            VBox empty = new VBox(6);
            empty.setAlignment(Pos.CENTER);
            empty.setPadding(new Insets(30, 16, 30, 16));
            Label glyph = new Label("◌");
            glyph.setStyle("-fx-text-fill: #33302B; -fx-font-size: 26px;");
            Label t = new Label("All caught up");
            t.getStyleClass().add("empty-state-title");
            Label m = new Label("Transaction and price alerts will appear here.");
            m.getStyleClass().add("empty-state-message");
            empty.getChildren().addAll(glyph, t, m);
            panel.getChildren().add(empty);
        } else {
            VBox list = new VBox(0);
            for (Notification n : items) {
                com.cryptovault.components.NotificationItem row =
                        new com.cryptovault.components.NotificationItem(n);
                row.setOnMouseClicked(ev -> {
                    if (!n.isRead()) {
                        notificationService.markRead(n.getId());
                        refreshPanelAndBadge();
                    }
                });
                row.setStyle("-fx-cursor: hand;");
                list.getChildren().add(row);
            }
            ScrollPane scroll = new ScrollPane(list);
            scroll.setFitToWidth(true);
            scroll.setPrefViewportHeight(320);
            scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
            panel.getChildren().add(scroll);
        }

        notifPopup = new Popup();
        notifPopup.setAutoHide(true);
        notifPopup.getContent().add(panel);
        notifPopup.show(notifButton.getScene().getWindow(),
                notifButton.localToScreen(0, notifButton.getHeight() + 8).getX() - 300,
                notifButton.localToScreen(0, notifButton.getHeight() + 8).getY());
    }

    private void refreshPanelAndBadge() {
        refreshNotifBadge();
        // Rebuild panel content in place if open.
        if (notifPopup != null && notifPopup.isShowing()) {
            notifPopup.hide();
            toggleNotificationPanel();
        }
    }

    private void refreshNotifBadge() {
        int unread = notificationService.unreadCount();
        if (unread > 0) {
            notifBadge.setText(unread > 99 ? "99+" : String.valueOf(unread));
            notifBadge.setVisible(true);
            notifBadge.setManaged(true);
        } else {
            notifBadge.setVisible(false);
            notifBadge.setManaged(false);
        }
    }

    // ============================ TICKER ==================================

    private static final String[] TICKER_SYMBOLS = {"BTC", "ETH", "SOL", "BNB", "XRP"};
    private final Map<String, Label> tickerPrices = new HashMap<>();
    private final Map<String, Label> tickerChanges = new HashMap<>();
    private final com.cryptovault.service.MarketService tickerService =
            new com.cryptovault.service.impl.MarketServiceImpl();

    private void startTicker() {
        if (tickerBox == null) return;
        for (String sym : TICKER_SYMBOLS) {
            Label symL = new Label(sym);
            symL.setStyle("-fx-text-fill: #B5AA8D; -fx-font-size: 10px; -fx-font-weight: bold;");
            Label priceL = new Label("—");
            priceL.setStyle("-fx-text-fill: #F4EFE6; -fx-font-size: 11px; -fx-font-weight: bold;");
            Label chgL = new Label("—");
            chgL.setStyle("-fx-font-size: 10px;");
            tickerPrices.put(sym, priceL);
            tickerChanges.put(sym, chgL);
            HBox item = new HBox(6, symL, priceL, chgL);
            item.setAlignment(Pos.CENTER_LEFT);
            tickerBox.getChildren().add(item);
        }
        javafx.animation.Timeline timeline = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.seconds(5), e -> refreshTicker()));
        timeline.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        timeline.play();
        refreshTicker();
    }

    private void refreshTicker() {
        javafx.concurrent.Task<java.util.Map<String, com.cryptovault.model.CoinPrice>> task =
                new javafx.concurrent.Task<>() {
                    @Override protected java.util.Map<String, com.cryptovault.model.CoinPrice> call() {
                        try {
                            return tickerService.getPrices(List.of(TICKER_SYMBOLS));
                        } catch (RuntimeException ex) {
                            return java.util.Map.of();
                        }
                    }
                };
        task.setOnSucceeded(e -> {
            var prices = task.getValue();
            java.text.NumberFormat usd = java.text.NumberFormat.getCurrencyInstance(java.util.Locale.US);
            for (String sym : TICKER_SYMBOLS) {
                var p = prices.get(sym);
                Label priceL = tickerPrices.get(sym);
                Label chgL = tickerChanges.get(sym);
                if (p == null || p.priceUsd() == null) {
                    priceL.setText("—"); chgL.setText("—");
                    continue;
                }
                priceL.setText(usd.format(p.priceUsd()));
                if (p.change24hPct() != null) {
                    double chg = p.change24hPct().doubleValue();
                    chgL.setText(String.format(java.util.Locale.US, "%+.1f%%", chg));
                    chgL.setStyle("-fx-font-size: 10px; -fx-text-fill: "
                            + (chg >= 0 ? "#5FBF8F" : "#E5786D") + ";");
                }
            }
        });
        new Thread(task, "ticker-refresh").start();
    }

    // ============================ USER MENU ===============================

    private Popup userMenuPopup;

    private void toggleUserMenu() {
        if (userMenuPopup != null && userMenuPopup.isShowing()) {
            userMenuPopup.hide();
            return;
        }

        VBox menu = new VBox(2);
        menu.setPadding(new Insets(6));
        menu.getStyleClass().add("menu-popup");
        menu.setPrefWidth(220);

        Label header = new Label(currentUser.getFullName());
        header.setStyle("-fx-font-weight: bold; -fx-text-fill: #F4EFE6; -fx-font-size: 13px; -fx-padding: 8 14 2 14;");
        Label sub = new Label(currentUser.getEmail());
        sub.setStyle("-fx-text-fill: #8B8577; -fx-font-size: 11px; -fx-padding: 0 14 8 14;");
        menu.getChildren().addAll(header, sub, new Separator());

        menu.getChildren().add(menuItem("◉  Profile", () -> {
            userMenuPopup.hide();
            navigationService.navigate(NavigationService.Page.PROFILE);
        }));
        menu.getChildren().add(menuItem("⚙  Settings", () -> {
            userMenuPopup.hide();
            navigationService.navigate(NavigationService.Page.SETTINGS);
        }));
        menu.getChildren().add(new Separator());
        menu.getChildren().add(menuItem("⏻  Sign out", this::onLogout, true));

        userMenuPopup = new Popup();
        userMenuPopup.setAutoHide(true);
        userMenuPopup.getContent().add(menu);
        userMenuPopup.show(userChip.getScene().getWindow(),
                userChip.localToScreen(0, userChip.getHeight() + 6).getX() - 120,
                userChip.localToScreen(0, userChip.getHeight() + 6).getY());
    }

    private Button menuItem(String text, Runnable action) {
        return menuItem(text, action, false);
    }

    private Button menuItem(String text, Runnable action, boolean danger) {
        Button b = new Button(text);
        b.getStyleClass().add("menu-item");
        if (danger) b.getStyleClass().add("menu-item-danger");
        b.setMaxWidth(Double.MAX_VALUE);
        b.setAlignment(Pos.CENTER_LEFT);
        b.setOnAction(e -> action.run());
        return b;
    }

    // ============================ LOGOUT ==================================

    @FXML
    private void onLogout() {
        // Drop the badge subscription first: disarms in-flight events and
        // queued Platform.runLater callbacks, then removes the listener so
        // a later login's MainController registers cleanly.
        badgeSubscription.unregister();
        authService.logout();
        goToLogin();
    }

    private void goToLogin() {
        try {
            Parent root = FXMLLoader.load(getClass().getResource("/fxml/login.fxml"));
            Stage stage = (Stage) userName.getScene().getWindow();
            Scene scene = new Scene(root, 1100, 700);
            scene.getStylesheets().add(getClass().getResource("/css/auth.css").toExternalForm());
            stage.setScene(scene);
            stage.setTitle("CryptoVault — Sign In");
            stage.setMinWidth(980);
            stage.setMinHeight(640);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot return to login screen", e);
        }
    }

    /** Emoji avatar when set, otherwise initials. */
    private String displayAvatar(User u) {
        String av = u.getAvatarUrl();
        if (av != null && av.codePoints().anyMatch(cp -> cp > 0x2000)) return av;
        return initials(u.getFullName());
    }

    private String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        sb.append(Character.toUpperCase(parts[0].charAt(0)));
        if (parts.length > 1) sb.append(Character.toUpperCase(parts[parts.length - 1].charAt(0)));
        return sb.toString();
    }
}
