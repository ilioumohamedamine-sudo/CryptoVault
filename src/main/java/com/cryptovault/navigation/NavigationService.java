package com.cryptovault.navigation;

import com.cryptovault.model.Role;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * Central view manager. Owns the content host, resolves pages, enforces
 * role-based access, and notifies listeners (header title, sidebar state).
 *
 * UI controllers must never hard-navigate by raw FXML paths — always go
 * through {@link #navigate(Page)} so authorization stays centralized.
 */
public class NavigationService {

    public enum Page {
        // ---- USER pages (order = sidebar order) ----
        HOME("home", "Home", "Overview", "⌂", Role.USER,
                false, null, null, null),
        MARKET("market", "Cryptocurrencies", "Markets", "◈", Role.USER,
                false, null, null, null),
        DASHBOARD("dashboard", "Portfolio", "Portfolio", "▦", Role.USER,
                false, null, null, null),
        WATCHLIST("watchlist", "Watchlist", "Markets", "☆", Role.USER,
                false, null, null, null),
        WALLETS("wallets", "My Wallets", "Portfolio", "▣", Role.USER,
                false, null, null, null),
        TRADING("trading", "Trading Simulator", "Trade", "⇄", Role.USER,
                false, null, null, null),
        ANALYTICS("analytics", "Portfolio Analytics", "Intelligence", "◔", Role.USER,
                false, null, null, null),
        TRANSACTIONS("transactions", "Transactions", "History", "≡", Role.USER,
                false, null, null, null),
        NOTIFICATIONS("notifications", "Notifications", "Inbox", "◉", Role.USER,
                false, null, null, null),
        PROFILE("profile", "Profile", "Account", "◉", Role.USER,
                false, null, null, null),
        SETTINGS("settings", "Settings", "Account", "⚙", Role.USER,
                false, null, null, null),

        // ---- ADMIN pages ----
        ADMIN_DASHBOARD("admin/dashboard", "Admin Dashboard", "Administration", "⬢", Role.ADMIN,
                false, null, null, null),
        ADMIN_USERS("admin/users", "User Management", "Administration", "☷", Role.ADMIN,
                false, null, null, null),
        ADMIN_CRYPTOS("admin/cryptos", "Cryptocurrency Management", "Administration", "◈", Role.ADMIN,
                false, null, null, null),
        ADMIN_TRANSACTIONS("admin/transactions", "Transaction Monitor", "Administration", "≡", Role.ADMIN,
                false, null, null, null),
        ADMIN_AUDIT("admin/audit", "Audit Logs", "Administration", "≣", Role.ADMIN,
                false, null, null, null);

        public final String file;
        public final String title;
        public final String breadcrumb;
        public final String icon;
        public final String label;
        public final Role requiredRole;
        public final boolean placeholder;
        public final String placeholderTitle;
        public final String placeholderMessage;
        public final String phaseLabel;

        Page(String file, String title, String breadcrumb, String icon, Role requiredRole,
             boolean placeholder, String placeholderTitle, String placeholderMessage, String phaseLabel) {
            this.file = file;
            this.title = title;
            this.breadcrumb = breadcrumb;
            this.icon = icon;
            this.label = title;
            this.requiredRole = requiredRole;
            this.placeholder = placeholder;
            this.placeholderTitle = placeholderTitle;
            this.placeholderMessage = placeholderMessage;
            this.phaseLabel = phaseLabel;
        }

        public String fxmlPath() {
            return placeholder ? "/fxml/pages/_placeholder.fxml" : "/fxml/pages/" + file + ".fxml";
        }

        /** Pages a role is allowed to see in navigation. */
        public static Page[] forRole(Role role) {
            return java.util.Arrays.stream(values())
                    .filter(p -> p.requiredRole == role || p == SETTINGS)
                    .toArray(Page[]::new);
        }
    }

    private final StackPane contentHost;
    private Page current;
    private Consumer<Page> navigationListener;

    /** One-shot deep-link payloads consumed by the target page on load. */
    private String pendingCoinSymbol;
    private String pendingTradeSymbol;

    public NavigationService(StackPane contentHost) {
        this.contentHost = contentHost;
    }

    /** Open the market explorer straight into a coin's detail view. */
    public void navigateToCoin(String symbolOrGeckoId) {
        pendingCoinSymbol = symbolOrGeckoId;
        navigate(Page.MARKET);
    }

    /** Open the trading simulator with a coin preselected. */
    public void navigateToTrade(String symbolOrGeckoId) {
        pendingTradeSymbol = symbolOrGeckoId;
        navigate(Page.TRADING);
    }

    /** Returns and clears the pending coin symbol (null when none). */
    public String consumePendingCoin() {
        String s = pendingCoinSymbol;
        pendingCoinSymbol = null;
        return s;
    }

    /** Returns and clears the pending trade symbol (null when none). */
    public String consumePendingTrade() {
        String s = pendingTradeSymbol;
        pendingTradeSymbol = null;
        return s;
    }

    public void setNavigationListener(Consumer<Page> listener) {
        this.navigationListener = listener;
    }

    public Page currentPage() {
        return current;
    }

    /** Navigate with centralized authorization. */
    public void navigate(Page page) {
        // Centralized authorization — not just hidden buttons.
        if (page.requiredRole == Role.ADMIN) {
            Authorization.requireAdmin();
        } else {
            Authorization.requireAuthenticated();
        }

        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(page.fxmlPath()));
            Parent root = loader.load();

            if (page.placeholder && loader.getController() instanceof PlaceholderController pc) {
                pc.configure(page);
            }
            if (loader.getController() instanceof Navigable navigable) {
                navigable.setNavigation(this);
            }

            contentHost.getChildren().setAll(root);
            current = page;
            if (navigationListener != null) navigationListener.accept(page);
        } catch (IOException e) {
            System.err.println("[Navigation] Failed to load " + page.fxmlPath());
            e.printStackTrace(System.err);
            showError("Failed to load page: " + page.title);
        } catch (Exception e) {
            // Authorization failures etc. — surface a clean message.
            System.err.println("[Navigation] Error navigating to " + page.title);
            e.printStackTrace(System.err);
            showError(e.getMessage() != null ? e.getMessage() : "Navigation denied");
        }
    }

    private void showError(String message) {
        Label error = new Label("⚠  " + message);
        error.getStyleClass().add("error-label");
        error.setStyle("-fx-font-size: 16px; -fx-padding: 40;");
        contentHost.getChildren().setAll(error);
    }
}
