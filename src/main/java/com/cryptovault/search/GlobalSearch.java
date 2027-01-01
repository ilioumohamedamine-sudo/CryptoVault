package com.cryptovault.search;

import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.navigation.NavigationService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure matching logic for the global header search (Ctrl+K).
 * No JavaFX dependencies — unit-tested directly.
 *
 * Result kinds:
 *  - PAGE   → navigate to a NavigationService.Page
 *  - COIN   → open the coin detail (symbol or gecko id)
 *  - USER   → jump to admin user management
 */
public final class GlobalSearch {

    public enum Kind { PAGE, COIN, USER }

    public record Result(Kind kind, NavigationService.Page page,
                         String symbolOrGeckoId, User user,
                         String title, String subtitle) {
        public static Result ofPage(NavigationService.Page p) {
            return new Result(Kind.PAGE, p, null, null, p.title, p.breadcrumb);
        }
        public static Result ofCoin(CoinMarketData c) {
            return new Result(Kind.COIN, null,
                    c.getSymbol() != null ? c.getSymbol() : c.getGeckoId(),
                    null, c.getName() != null ? c.getName() : c.getSymbol(),
                    c.getSymbol());
        }
        public static Result ofUser(User u) {
            return new Result(Kind.USER, NavigationService.Page.ADMIN_USERS,
                    null, u, u.getFullName() != null ? u.getFullName() : u.getUsername(),
                    u.getUsername() + " · " + u.getEmail());
        }
    }

    private GlobalSearch() { }

    /** Pages visible to the role whose title/label/breadcrumb contains the query. */
    public static List<Result> matchPages(String query, Role role) {
        List<Result> out = new ArrayList<>();
        if (query == null || query.isBlank()) return out;
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (NavigationService.Page p : NavigationService.Page.forRole(role)) {
            if (contains(p.title, q) || contains(p.label, q)
                    || contains(p.breadcrumb, q)) {
                out.add(Result.ofPage(p));
            }
        }
        return out;
    }

    /** Crypto assets matching symbol or name. */
    public static List<Result> matchCoins(String query, List<CoinMarketData> coins) {
        List<Result> out = new ArrayList<>();
        if (query == null || query.isBlank() || coins == null) return out;
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (CoinMarketData c : coins) {
            if (contains(c.getSymbol(), q) || contains(c.getName(), q)) {
                out.add(Result.ofCoin(c));
                if (out.size() >= 8) break;
            }
        }
        return out;
    }

    /** Users matching username, email or full name (admin only). */
    public static List<Result> matchUsers(String query, List<User> users) {
        List<Result> out = new ArrayList<>();
        if (query == null || query.isBlank() || users == null) return out;
        String q = query.trim().toLowerCase(Locale.ROOT);
        for (User u : users) {
            if (contains(u.getUsername(), q) || contains(u.getEmail(), q)
                    || contains(u.getFullName(), q)) {
                out.add(Result.ofUser(u));
                if (out.size() >= 6) break;
            }
        }
        return out;
    }

    private static boolean contains(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(needle);
    }
}
