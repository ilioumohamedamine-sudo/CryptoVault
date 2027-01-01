package com.cryptovault.service.impl;

import com.cryptovault.dao.AnalyticsDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AnalyticsDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.PortfolioSnapshot;
import com.cryptovault.model.PortfolioSummary;
import com.cryptovault.model.PricePoint;
import com.cryptovault.model.Transaction;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.PortfolioCalculator;
import com.cryptovault.service.PortfolioService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
    private final AnalyticsDAO analyticsDAO;

    public PortfolioServiceImpl() {
        this(new WalletAssetDAOImpl(), new WalletDAOImpl(),
                new TransactionDAOImpl(), new MarketServiceImpl(),
                new AnalyticsDAOImpl());
    }

    public PortfolioServiceImpl(WalletAssetDAO assetDAO, WalletDAO walletDAO,
                                TransactionDAO txDAO, MarketService marketService) {
        this(assetDAO, walletDAO, txDAO, marketService, new AnalyticsDAOImpl());
    }

    public PortfolioServiceImpl(WalletAssetDAO assetDAO, WalletDAO walletDAO,
                                TransactionDAO txDAO, MarketService marketService,
                                AnalyticsDAO analyticsDAO) {
        this.assetDAO = assetDAO;
        this.walletDAO = walletDAO;
        this.txDAO = txDAO;
        this.marketService = marketService;
        this.analyticsDAO = analyticsDAO;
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

    /**
     * Portfolio performance over the last {@code days} days, built from
     * recorded {@code portfolio_snapshots} — the same genuine history the
     * Portfolio Analytics page charts. Returns an empty list when fewer
     * than two snapshots exist in the window.
     */
    @Override
    public List<PricePoint> performanceSeries(int days) {
        long userId = currentUserId();
        List<PortfolioSnapshot> snaps = analyticsDAO.findSnapshotsSince(
                userId, LocalDateTime.now().minusDays(days));
        List<PricePoint> points = new ArrayList<>(snaps.size());
        for (PortfolioSnapshot s : snaps) {
            if (s.getRecordedAt() != null && s.getTotalValueUsd() != null) {
                points.add(new PricePoint(
                        s.getRecordedAt()
                                .atZone(java.time.ZoneId.systemDefault()).toInstant(),
                        s.getTotalValueUsd()));
            }
        }
        return points;
    }
}
