package com.cryptovault.service.impl;

import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.WatchlistDAO;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.WatchlistDAOImpl;
import com.cryptovault.model.CoinMarketData;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.WatchlistService;
import com.cryptovault.validation.ValidationException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class WatchlistServiceImpl implements WatchlistService {

    private final WatchlistDAO watchlistDAO;
    private final CryptoDAO cryptoDAO;
    private final MarketService marketService;

    public WatchlistServiceImpl() {
        this(new WatchlistDAOImpl(), new CryptoDAOImpl(), new MarketServiceImpl());
    }

    public WatchlistServiceImpl(WatchlistDAO watchlistDAO, CryptoDAO cryptoDAO,
                                MarketService marketService) {
        this.watchlistDAO = watchlistDAO;
        this.cryptoDAO = cryptoDAO;
        this.marketService = marketService;
    }

    private long currentUserId() {
        Authorization.requireAuthenticated();
        return SessionManager.currentUser().getId();
    }

    @Override
    public boolean add(String symbolOrGeckoId) {
        long userId = currentUserId();
        Cryptocurrency coin = resolve(symbolOrGeckoId);
        if (coin == null) {
            throw new ValidationException("Unknown cryptocurrency: " + symbolOrGeckoId);
        }
        return watchlistDAO.add(userId, coin.getId());
    }

    @Override
    public boolean remove(String symbolOrGeckoId) {
        long userId = currentUserId();
        Cryptocurrency coin = resolve(symbolOrGeckoId);
        if (coin == null) return false;
        return watchlistDAO.remove(userId, coin.getId());
    }

    @Override
    public Set<Long> watchlistedCryptoIds() {
        return watchlistDAO.findCryptoIdsByUser(currentUserId());
    }

    @Override
    public boolean isWatchlisted(long cryptoId) {
        return watchlistDAO.exists(currentUserId(), cryptoId);
    }

    @Override
    public List<CoinMarketData> watchlistQuotes() {
        long userId = currentUserId();
        Set<Long> ids = watchlistDAO.findCryptoIdsByUser(userId);
        if (ids.isEmpty()) return List.of();

        List<Cryptocurrency> coins = new ArrayList<>();
        for (Cryptocurrency c : cryptoDAO.findAll()) {
            if (ids.contains(c.getId())) coins.add(c);
        }

        // Market quotes for watchlisted coins (cached service call).
        List<CoinMarketData> quotes = new ArrayList<>();
        try {
            var overview = marketService.getMarketOverview();
            for (CoinMarketData m : overview.coins()) {
                if (m.getGeckoId() != null && coins.stream()
                        .anyMatch(c -> m.getGeckoId().equals(c.getGeckoId()))) {
                    quotes.add(m);
                }
            }
        } catch (Exception ignored) {
            // Fall through — return catalogue rows with null prices below.
        }

        // Ensure every watchlisted coin appears even without market data.
        Set<String> quoted = new java.util.HashSet<>();
        for (CoinMarketData m : quotes) quoted.add(m.getGeckoId());
        for (Cryptocurrency c : coins) {
            if (c.getGeckoId() == null || !quoted.contains(c.getGeckoId())) {
                CoinMarketData m = new CoinMarketData();
                m.setGeckoId(c.getGeckoId());
                m.setSymbol(c.getSymbol());
                m.setName(c.getName());
                m.setImageUrl(c.getLogoUrl());
                quotes.add(m);
            }
        }
        return quotes;
    }

    private Cryptocurrency resolve(String symbolOrGeckoId) {
        if (symbolOrGeckoId == null || symbolOrGeckoId.isBlank()) return null;
        String key = symbolOrGeckoId.trim();
        String upper = key.toUpperCase(Locale.ROOT);
        for (Cryptocurrency c : cryptoDAO.findAll()) {
            if (upper.equals(c.getSymbol() != null ? c.getSymbol().toUpperCase(Locale.ROOT) : null)
                    || key.equalsIgnoreCase(c.getGeckoId())) {
                return c;
            }
        }
        return null;
    }
}
