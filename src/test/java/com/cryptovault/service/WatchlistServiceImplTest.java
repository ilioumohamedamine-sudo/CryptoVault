package com.cryptovault.service;

import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.WatchlistDAO;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WatchlistDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.User;
import com.cryptovault.security.NotAuthenticatedException;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.service.impl.WatchlistServiceImpl;
import com.cryptovault.validation.ValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Watchlist integration tests against real MariaDB (market data stubbed). */
class WatchlistServiceImplTest {

    private static AuthServiceImpl authService;
    private static CryptoDAO cryptoDAO;
    private static WatchlistDAO watchlistDAO;

    private final java.util.List<Long> createdUserIds = new java.util.ArrayList<>();

    /** Minimal market stub: overview returns one BTC row, no global stats. */
    private static MarketService stubMarket() {
        return new MarketService() {
            @Override
            public Map<String, com.cryptovault.model.CoinPrice> getPrices(List<String> symbols) {
                return Map.of();
            }
            @Override
            public boolean isStale() { return true; }
            @Override
            public List<double[]> getMarketChart(String geckoId, int days) { return List.of(); }
            @Override
            public com.cryptovault.model.MarketOverview getMarketOverview() {
                CoinMarketData btc = new CoinMarketData();
                btc.setGeckoId("bitcoin");
                btc.setSymbol("BTC");
                btc.setName("Bitcoin");
                btc.setPriceUsd(new BigDecimal("50000"));
                btc.setChange24hPct(new BigDecimal("1.5"));
                return new com.cryptovault.model.MarketOverview(
                        new com.cryptovault.model.GlobalStats(), List.of(btc), true, Instant.now());
            }
            @Override
            public com.cryptovault.model.CoinDetail getCoinDetail(String s) {
                throw new com.cryptovault.api.MarketDataException("stub");
            }
            @Override
            public List<com.cryptovault.model.PricePoint> coinPriceSeries(String g, int d) {
                return List.of();
            }
        };
    }

    private WatchlistServiceImpl service() {
        return new WatchlistServiceImpl(watchlistDAO, cryptoDAO, stubMarket());
    }

    @BeforeAll
    static void setUpClass() {
        try {
            DatabaseManager.testConnection();
        } catch (Exception e) {
            assumeTrue(false, "MariaDB not reachable — skipping: " + e.getMessage());
            return;
        }
        cryptoDAO = new CryptoDAOImpl();
        watchlistDAO = new WatchlistDAOImpl();
        authService = new AuthServiceImpl(new UserDAOImpl(), new WalletDAOImpl(),
                new com.cryptovault.dao.impl.AuditDAOImpl());
    }

    @AfterEach
    void tearDown() {
        SessionManager.logout();
        for (long id : createdUserIds) {
            try {
                new UserDAOImpl().deleteById(id);
            } catch (Exception ignored) {
            }
        }
        createdUserIds.clear();
    }

    private User registerAndLogin(String tag) {
        String email = "wl-" + tag + "-" + UUID.randomUUID() + "@cryptovault.test";
        User u = authService.register(tag, email, "Passw0rd!", "Passw0rd!");
        createdUserIds.add(u.getId());
        SessionManager.logout();
        return authService.login(email, "Passw0rd!");
    }

    @Test
    void requiresAuthentication() {
        SessionManager.logout();
        assertThrows(NotAuthenticatedException.class, () -> service().add("BTC"));
        assertThrows(NotAuthenticatedException.class, () -> service().watchlistedCryptoIds());
        assertThrows(NotAuthenticatedException.class, () -> service().watchlistQuotes());
    }

    @Test
    void addAndRemoveWatchlistEntry() {
        registerAndLogin("add");
        assertTrue(service().add("BTC"));
        assertTrue(service().isWatchlisted(btcId()));

        assertTrue(service().remove("BTC"));
        assertFalse(service().isWatchlisted(btcId()));
    }

    @Test
    void duplicateAddReturnsFalse() {
        registerAndLogin("dup");
        assertTrue(service().add("BTC"));
        assertFalse(service().add("BTC"));   // case-insensitive too
        assertFalse(service().add("btc"));
        assertEquals(1, service().watchlistedCryptoIds().size());
    }

    @Test
    void addByGeckoIdAlsoWorks() {
        registerAndLogin("gecko");
        assertTrue(service().add("bitcoin"));
        assertTrue(service().isWatchlisted(btcId()));
    }

    @Test
    void unknownCoinRejected() {
        registerAndLogin("unknown");
        assertThrows(ValidationException.class, () -> service().add("NOTACOIN"));
        assertThrows(ValidationException.class, () -> service().add("   "));
    }

    @Test
    void watchlistIsolatedPerUser() {
        User a = registerAndLogin("isoA");
        service().add("BTC");
        service().add("ETH");

        User b = registerAndLogin("isoB");
        assertTrue(service().watchlistedCryptoIds().isEmpty());
        assertFalse(service().isWatchlisted(btcId()));

        // B cannot remove A's entries — DAO scopes by user_id.
        assertFalse(service().remove("BTC"));
        assertEquals(2, watchlistDAO.findCryptoIdsByUser(a.getId()).size());

        // Quotes only include B's (empty) watchlist.
        assertTrue(service().watchlistQuotes().isEmpty());
    }

    @Test
    void watchlistQuotesIncludeMarketData() {
        registerAndLogin("quotes");
        service().add("BTC");
        service().add("ETH"); // no market stub row → still listed, null price

        List<CoinMarketData> quotes = service().watchlistQuotes();
        assertEquals(2, quotes.size());
        CoinMarketData btc = quotes.stream()
                .filter(q -> "BTC".equals(q.getSymbol())).findFirst().orElseThrow();
        assertEquals(0, new BigDecimal("50000").compareTo(btc.getPriceUsd()));
        CoinMarketData eth = quotes.stream()
                .filter(q -> "ETH".equals(q.getSymbol())).findFirst().orElseThrow();
        assertNull(eth.getPriceUsd()); // unavailable ≠ zero
    }

    private long btcId() {
        return cryptoDAO.findAll().stream()
                .filter(c -> "BTC".equalsIgnoreCase(c.getSymbol()))
                .findFirst().orElseThrow().getId();
    }
}
