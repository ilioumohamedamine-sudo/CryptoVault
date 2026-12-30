package com.cryptovault.service.impl;

import com.cryptovault.api.MarketDataException;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.PortfolioSummary;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.Transaction;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.PortfolioCalculator;
import com.cryptovault.service.PortfolioService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PortfolioService — every query is scoped to the authenticated user's id.
 * Authorization is enforced here, not only in navigation.
 */
public class PortfolioServiceImpl implements PortfolioService {

    private final WalletAssetDAO assetDAO;
    private final WalletDAO walletDAO;
    private final TransactionDAO txDAO;
    private final MarketService marketService;

    public PortfolioServiceImpl() {
        this(new WalletAssetDAOImpl(), new WalletDAOImpl(),
                new TransactionDAOImpl(), new MarketServiceImpl());
    }

    public PortfolioServiceImpl(WalletAssetDAO assetDAO, WalletDAO walletDAO,
                                TransactionDAO txDAO, MarketService marketService) {
        this.assetDAO = assetDAO;
        this.walletDAO = walletDAO;
        this.txDAO = txDAO;
        this.marketService = marketService;
    }

    private long currentUserId() {
        Authorization.requireAuthenticated();
        return SessionManager.currentUser().getId();
    }

    @Override
    public PortfolioSummary getSummary() {
        long userId = currentUserId();

        List<AssetHolding> holdings = assetDAO.findHoldingsByUser(userId);
        int walletCount = walletDAO.findByUser(userId).size();

        // Fetch market prices for held symbols.
        List<String> symbols = holdings.stream()
                .map(AssetHolding::getSymbol).distinct().toList();
        Map<String, CoinPrice> prices;
        try {
            prices = marketService.getPrices(symbols);
        } catch (Exception e) {
            prices = Map.of();
        }

        PortfolioCalculator.enrichWithPrices(holdings, prices);

        PortfolioSummary s = new PortfolioSummary();
        s.setTotalValueUsd(PortfolioCalculator.sumValue(holdings));
        s.setTotalInvestedUsd(PortfolioCalculator.sumInvested(holdings));
        s.setUnrealizedPlUsd(s.getTotalValueUsd().subtract(s.getTotalInvestedUsd()));
        s.setUnrealizedPlPct(PortfolioCalculator.pctOf(
                s.getUnrealizedPlUsd(), s.getTotalInvestedUsd()));
        s.setCryptoCount(holdings.size());
        s.setWalletCount(walletCount);
        s.setMarketDataAvailable(!holdings.isEmpty()
                && holdings.stream().anyMatch(AssetHolding::isPriceAvailable));
        s.setHoldings(holdings);
        return s;
    }

    @Override
    public List<Transaction> recentTransactions(int limit) {
        return txDAO.findByUser(currentUserId(), limit);
    }

    @Override
    public boolean isMarketDataStale() {
        return marketService.isStale();
    }

    @Override
    public List<PricePoint> performanceSeries(int days) {
        long userId = currentUserId();
        List<AssetHolding> holdings = assetDAO.findHoldingsByUser(userId);
        List<AssetHolding> priced = holdings.stream()
                .filter(h -> h.getGeckoId() != null && !h.getGeckoId().isBlank())
                .toList();
        if (priced.isEmpty()) return List.of();

        // Fetch each coin's historical series; align on timestamps by
        // summing value = qty × historical price for current holdings.
        Map<Long, List<double[]>> series = new HashMap<>();
        for (AssetHolding h : priced) {
            try {
                series.put(h.getCryptoId(), marketService.getMarketChart(h.getGeckoId(), days));
            } catch (MarketDataException e) {
                // Skip coins with unavailable history rather than fabricate.
            }
        }
        if (series.isEmpty()) return List.of();

        // Time axis = timestamps of the longest series, downsampled to <=90 pts.
        List<double[]> axis = series.values().stream()
                .max((a, b) -> Integer.compare(a.size(), b.size()))
                .orElse(List.of());
        if (axis.isEmpty()) return List.of();

        int step = Math.max(1, axis.size() / 90);
        List<PricePoint> points = new ArrayList<>();
        for (int i = 0; i < axis.size(); i += step) {
            double[] t = axis.get(i);
            long ts = (long) t[0];
            BigDecimal total = BigDecimal.ZERO;
            for (AssetHolding h : priced) {
                List<double[]> s = series.get(h.getCryptoId());
                if (s == null || s.isEmpty()) continue;
                double[] nearest = nearestByTimestamp(s, ts);
                total = total.add(h.getQuantity().multiply(BigDecimal.valueOf(nearest[1])));
            }
            points.add(new PricePoint(Instant.ofEpochMilli(ts),
                    total.setScale(2, java.math.RoundingMode.HALF_UP)));
        }
        return points;
    }

    /** Binary-search nearest point by millisecond timestamp. */
    private static double[] nearestByTimestamp(List<double[]> series, long ts) {
        int lo = 0, hi = series.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if ((long) series.get(mid)[0] < ts) lo = mid + 1; else hi = mid;
        }
        if (lo > 0) {
            long dPrev = Math.abs((long) series.get(lo - 1)[0] - ts);
            long dNext = Math.abs((long) series.get(lo)[0] - ts);
            if (dPrev <= dNext) return series.get(lo - 1);
        }
        return series.get(lo);
    }
}
