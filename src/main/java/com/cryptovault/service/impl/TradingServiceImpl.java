package com.cryptovault.service.impl;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.config.AppConfig;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AssetHolding;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.TradeOrder;
import com.cryptovault.model.TradeQuote;
import com.cryptovault.model.TradeResult;
import com.cryptovault.model.TradeValidationResult;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.TradingFee;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.utils.AuditMeta;
import com.cryptovault.service.InsufficientFundsException;
import com.cryptovault.service.MarketService;
import com.cryptovault.service.PortfolioAnalyticsService;
import com.cryptovault.service.PriceChangedException;
import com.cryptovault.service.QuoteExpiredException;
import com.cryptovault.service.TradingFeeService;
import com.cryptovault.service.TradingService;
import com.cryptovault.validation.ValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simulated trading engine.
 *
 * Cash model: USD is a pseudo-asset row in `cryptocurrencies` (gecko_id NULL)
 * held in wallet_assets like any coin, priced at a fixed $1.00 by
 * MarketService. BUY debits USD / credits crypto; SELL debits crypto /
 * credits USD; SWAP converts crypto → crypto directly.
 *
 * Quote lifecycle: createQuote() prices the order and stores a snapshot in
 * an in-memory registry (single-instance desktop app). executeQuote()
 * consumes the quote exactly once: it checks expiry, re-fetches live prices,
 * rejects drift beyond tolerance, flips state NEW→PROCESSING atomically
 * (double-submission safe), then runs one DB transaction that locks the
 * wallet row FOR UPDATE — serializing all trades on that wallet — updates
 * wallet_assets, writes transaction legs and an audit entry, and commits
 * or rolls back completely. Only a committed trade marks the quote
 * EXECUTED; a failed transaction marks it FAILED (terminal — a fresh
 * quote is required, so a partially-failed trade can never be retried
 * silently against stale pricing).
 */
public class TradingServiceImpl implements TradingService {

    private static final int QTY_SCALE = 18;
    private static final int MONEY_SCALE = 8;
    private static final String CASH = MarketServiceImpl.CASH_SYMBOL;
    private static final Duration QUOTE_TTL = Duration.ofSeconds(AppConfig.tradeQuoteTtlSeconds());
    private static final BigDecimal PRICE_TOLERANCE = AppConfig.tradePriceTolerance();

    private enum QuoteState { NEW, PROCESSING, EXECUTED, FAILED, EXPIRED }

    private static final class QuoteEntry {
        final TradeQuote quote;
        QuoteState state = QuoteState.NEW;
        QuoteEntry(TradeQuote q) { this.quote = q; }
    }

    private final WalletDAO walletDAO;
    private final WalletAssetDAO assetDAO;
    private final TransactionDAO txDAO;
    private final CryptoDAO cryptoDAO;
    private final MarketService marketService;
    private final com.cryptovault.dao.AuditDAO auditDAO;
    private final TradingFeeService feeService;
    private final Clock clock;
    /** Optional post-commit hook (portfolio snapshot). Null in tests. */
    private PortfolioAnalyticsService snapshotService;

    /** Optional post-commit notifier. Null in tests unless injected. */
    private com.cryptovault.service.NotificationService notificationService;

    private final Map<String, QuoteEntry> quotes = new ConcurrentHashMap<>();

    public TradingServiceImpl() {
        this(new WalletDAOImpl(), new WalletAssetDAOImpl(), new TransactionDAOImpl(),
                new CryptoDAOImpl(), new MarketServiceImpl(), new AuditDAOImpl(),
                new TradingFeeServiceImpl(), Clock.systemUTC());
        this.snapshotService = new PortfolioAnalyticsServiceImpl();
        this.notificationService = new com.cryptovault.service.impl.NotificationServiceImpl();
    }

    /** Wire the analytics snapshot recorder (production wiring). */
    public void setSnapshotService(PortfolioAnalyticsService s) {
        this.snapshotService = s;
    }

    /** Wire the notification producer (production wiring / tests). */
    public void setNotificationService(com.cryptovault.service.NotificationService s) {
        this.notificationService = s;
    }

    public TradingServiceImpl(WalletDAO walletDAO, WalletAssetDAO assetDAO,
                              TransactionDAO txDAO, CryptoDAO cryptoDAO,
                              MarketService marketService, AuditDAO auditDAO,
                              TradingFeeService feeService, Clock clock) {
        this.walletDAO = walletDAO;
        this.assetDAO = assetDAO;
        this.txDAO = txDAO;
        this.cryptoDAO = cryptoDAO;
        this.marketService = marketService;
        this.auditDAO = auditDAO;
        this.feeService = feeService;
        this.clock = clock;
    }

    // ============================ READ ====================================

    @Override
    public List<Cryptocurrency> tradableCoins() {
        return cryptoDAO.findActive().stream()
                .filter(c -> !CASH.equalsIgnoreCase(c.getSymbol()))
                .toList();
    }

    @Override
    public BigDecimal cashBalance(long walletId) {
        long userId = currentUserId();
        Wallet w = walletDAO.findById(walletId)
                .orElseThrow(() -> new ValidationException("Wallet not found"));
        if (w.getUserId() != userId) {
            throw new AccessDeniedException("You do not own this wallet");
        }
        Cryptocurrency usd = resolveCoin(CASH);
        if (usd == null) return BigDecimal.ZERO;
        return assetDAO.findByWalletId(walletId).stream()
                .filter(h -> h.getCryptoId() == usd.getId())
                .map(AssetHolding::getQuantity)
                .findFirst().orElse(BigDecimal.ZERO);
    }

    @Override
    public TradeValidationResult validate(TradeOrder order) {
        List<String> errors = new ArrayList<>();
        if (order == null) return TradeValidationResult.of("Order is required");
        if (order.getType() == null) errors.add("Trade type is required");
        if (order.getWalletId() <= 0) errors.add("Wallet is required");
        if (order.getAmount() == null || order.getAmount().signum() <= 0) {
            errors.add("Amount must be positive");
        }

        try {
            switch (order.getType() == null ? TradeOrder.Type.BUY : order.getType()) {
                case BUY -> {
                    if (resolveCoin(order.getToSymbol()) == null
                            || CASH.equalsIgnoreCase(order.getToSymbol())) {
                        errors.add("Select a cryptocurrency to buy");
                    }
                    if (order.getAmountMode() == null) errors.add("Amount mode is required");
                }
                case SELL -> {
                    if (resolveCoin(order.getFromSymbol()) == null
                            || CASH.equalsIgnoreCase(order.getFromSymbol())) {
                        errors.add("Select a cryptocurrency to sell");
                    }
                }
                case SWAP -> {
                    Cryptocurrency from = resolveCoin(order.getFromSymbol());
                    Cryptocurrency to = resolveCoin(order.getToSymbol());
                    if (from == null || CASH.equalsIgnoreCase(order.getFromSymbol())) {
                        errors.add("Select a source cryptocurrency");
                    }
                    if (to == null || CASH.equalsIgnoreCase(order.getToSymbol())) {
                        errors.add("Select a destination cryptocurrency");
                    }
                    if (from != null && to != null && from.getId() == to.getId()) {
                        errors.add("Cannot swap a currency into itself");
                    }
                }
            }
        } catch (Exception e) {
            errors.add("Invalid order: " + e.getMessage());
        }
        return errors.isEmpty() ? TradeValidationResult.ok()
                : new TradeValidationResult(false, errors);
    }

    @Override
    public List<Transaction> recentTrades(int limit) {
        long userId = currentUserId();
        return txDAO.findByUser(userId, Math.max(limit * 3, 30)).stream()
                .filter(t -> List.of("BUY", "SELL", "SWAP_BUY", "SWAP_SELL").contains(t.getType()))
                .limit(limit)
                .toList();
    }

    // ============================ QUOTES ==================================

    @Override
    public TradeQuote createQuote(TradeOrder order) {
        TradeValidationResult v = validate(order);
        if (!v.valid()) {
            throw new ValidationException(String.join("; ", v.errors()));
        }
        long userId = currentUserId();
        ownedWallet(order.getWalletId(), userId);

        TradeQuote q = new TradeQuote();
        q.setQuoteId(UUID.randomUUID().toString());
        q.setOrder(order);
        q.setAmount(order.getAmount());
        q.setAmountMode(order.getAmountMode());
        q.setCreatedAt(clock.instant());
        q.setExpiresAt(clock.instant().plus(QUOTE_TTL));

        switch (order.getType()) {
            case BUY -> quoteBuy(q, userId);
            case SELL -> quoteSell(q, userId);
            case SWAP -> quoteSwap(q, userId);
        }

        // Price snapshot for drift detection at execution.
        Map<String, BigDecimal> snap = new HashMap<>();
        if (!CASH.equalsIgnoreCase(q.getFromSymbol())) snap.put(q.getFromSymbol(), q.getFromPriceUsd());
        if (!CASH.equalsIgnoreCase(q.getToSymbol())) snap.put(q.getToSymbol(), q.getToPriceUsd());
        q.setPriceSnapshot(snap);

        purgeExpiredQuotes();
        quotes.put(q.getQuoteId(), new QuoteEntry(q));
        return q;
    }

    private void quoteBuy(TradeQuote q, long userId) {
        TradeOrder o = q.getOrder();
        Cryptocurrency to = resolveCoin(o.getToSymbol());
        q.setFromSymbol(CASH);
        q.setToSymbol(to.getSymbol().toUpperCase());
        q.setFromCoin(resolveCoin(CASH));
        q.setToCoin(to);
        q.setFromPriceUsd(BigDecimal.ONE);

        BigDecimal toPrice = requirePrice(to.getSymbol());
        q.setToPriceUsd(toPrice);

        BigDecimal qty;
        BigDecimal usdDebit;
        BigDecimal fee;
        if (o.getAmountMode() == TradeOrder.AmountMode.USD) {
            BigDecimal usdIn = o.getAmount().setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            fee = feeService.feeFor(usdIn).amountUsd();
            BigDecimal spendable = usdIn.subtract(fee);
            if (spendable.signum() <= 0) {
                throw new ValidationException("Amount too small to cover the trading fee");
            }
            qty = spendable.divide(toPrice, QTY_SCALE, RoundingMode.HALF_UP);
            usdDebit = usdIn;
        } else { // CRYPTO mode: amount = crypto quantity
            qty = o.getAmount().setScale(QTY_SCALE, RoundingMode.HALF_UP);
            if (qty.signum() <= 0) throw new ValidationException("Quantity must be positive");
            BigDecimal gross = qty.multiply(toPrice).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
            fee = feeService.feeFor(gross).amountUsd();
            usdDebit = gross.add(fee);
        }
        q.setSourceQuantity(BigDecimal.ZERO.setScale(QTY_SCALE));
        q.setDestQuantity(qty);
        q.setGrossUsd(qty.multiply(toPrice).setScale(MONEY_SCALE, RoundingMode.HALF_UP));
        q.setFeeUsd(fee);
        q.setUsdDebit(usdDebit);
        q.setNetUsd(usdDebit);

        // Buying-power check at quote time (re-checked under lock at execution).
        BigDecimal cash = cashBalance(o.getWalletId());
        q.setAvailableFrom(cash);
        if (cash.compareTo(usdDebit) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient USD balance: available " + cash.toPlainString()
                            + ", required " + usdDebit.toPlainString());
        }
    }

    private void quoteSell(TradeQuote q, long userId) {
        TradeOrder o = q.getOrder();
        Cryptocurrency from = resolveCoin(o.getFromSymbol());
        q.setFromSymbol(from.getSymbol().toUpperCase());
        q.setToSymbol(CASH);
        q.setFromCoin(from);
        q.setToCoin(resolveCoin(CASH));
        q.setToPriceUsd(BigDecimal.ONE);

        BigDecimal fromPrice = requirePrice(from.getSymbol());
        q.setFromPriceUsd(fromPrice);

        BigDecimal qty = o.getAmount().setScale(QTY_SCALE, RoundingMode.HALF_UP);
        if (qty.signum() <= 0) throw new ValidationException("Quantity must be positive");

        AssetHolding holding = assetOf(o.getWalletId(), from.getId());
        BigDecimal available = holding != null ? holding.getQuantity() : BigDecimal.ZERO;
        q.setAvailableFrom(available);
        if (available.compareTo(qty) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient " + from.getSymbol() + " balance: available "
                            + available.stripTrailingZeros().toPlainString()
                            + ", requested " + qty.stripTrailingZeros().toPlainString());
        }

        BigDecimal gross = qty.multiply(fromPrice).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal fee = feeService.feeFor(gross).amountUsd();
        BigDecimal net = gross.subtract(fee).max(BigDecimal.ZERO)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);

        // Realized P/L = net proceeds − proportional cost basis of sold qty.
        BigDecimal avgBuy = holding.getAvgBuyPrice() != null ? holding.getAvgBuyPrice() : BigDecimal.ZERO;
        BigDecimal costBasis = qty.multiply(avgBuy).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal realizedPl = net.subtract(costBasis).setScale(MONEY_SCALE, RoundingMode.HALF_UP);

        q.setSourceQuantity(qty);
        q.setDestQuantity(BigDecimal.ZERO.setScale(QTY_SCALE));
        q.setGrossUsd(gross);
        q.setFeeUsd(fee);
        q.setNetUsd(net);
        q.setUsdCredit(net);
        q.setRealizedPlUsd(realizedPl);
        q.setAvailableTo(holding.getTotalInvested());
    }

    private void quoteSwap(TradeQuote q, long userId) {
        TradeOrder o = q.getOrder();
        Cryptocurrency from = resolveCoin(o.getFromSymbol());
        Cryptocurrency to = resolveCoin(o.getToSymbol());
        q.setFromSymbol(from.getSymbol().toUpperCase());
        q.setToSymbol(to.getSymbol().toUpperCase());
        q.setFromCoin(from);
        q.setToCoin(to);

        BigDecimal fromPrice = requirePrice(from.getSymbol());
        BigDecimal toPrice = requirePrice(to.getSymbol());
        q.setFromPriceUsd(fromPrice);
        q.setToPriceUsd(toPrice);

        BigDecimal qty = o.getAmount().setScale(QTY_SCALE, RoundingMode.HALF_UP);
        if (qty.signum() <= 0) throw new ValidationException("Quantity must be positive");

        AssetHolding holding = assetOf(o.getWalletId(), from.getId());
        BigDecimal available = holding != null ? holding.getQuantity() : BigDecimal.ZERO;
        q.setAvailableFrom(available);
        if (available.compareTo(qty) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient " + from.getSymbol() + " balance: available "
                            + available.stripTrailingZeros().toPlainString()
                            + ", requested " + qty.stripTrailingZeros().toPlainString());
        }

        BigDecimal srcValue = qty.multiply(fromPrice).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal fee = feeService.feeFor(srcValue).amountUsd();
        BigDecimal netValue = srcValue.subtract(fee).max(BigDecimal.ZERO)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal destQty = netValue.divide(toPrice, QTY_SCALE, RoundingMode.HALF_UP);
        if (destQty.signum() <= 0) {
            throw new ValidationException("Swap amount too small to receive any " + to.getSymbol());
        }

        q.setSourceQuantity(qty);
        q.setDestQuantity(destQty);
        q.setGrossUsd(srcValue);
        q.setFeeUsd(fee);
        q.setNetUsd(netValue);
    }

    // ============================ EXECUTION ================================

    @Override
    public TradeResult executeQuote(String quoteId) {
        long userId = currentUserId();
        QuoteEntry entry = quotes.get(quoteId);
        if (entry == null) {
            throw new ValidationException("Unknown or already-expired quote — request a new one");
        }
        TradeQuote q = entry.quote;

        synchronized (entry) {
            if (entry.state == QuoteState.EXECUTED) {
                throw new IllegalStateException("This quote was already executed");
            }
            if (entry.state == QuoteState.PROCESSING) {
                throw new IllegalStateException("This quote is already being executed");
            }
            if (entry.state == QuoteState.FAILED) {
                throw new IllegalStateException(
                        "This quote failed during execution — request a fresh quote");
            }
            if (entry.state == QuoteState.EXPIRED
                    || clock.instant().isAfter(q.getExpiresAt())) {
                entry.state = QuoteState.EXPIRED;
                throw new QuoteExpiredException("Quote expired — request a fresh quote");
            }

            // Re-fetch live prices and compare with the quote snapshot.
            verifyPricesFresh(q);

            // Atomic single-consumption: NEW→PROCESSING blocks any concurrent
            // or repeat execution. EXECUTED is only set after the DB
            // transaction commits — a rollback leaves the quote FAILED, never
            // silently EXECUTED.
            entry.state = QuoteState.PROCESSING;
        }

        try {
            TradeResult result = executeInTransaction(q, userId);
            synchronized (entry) {
                entry.state = QuoteState.EXECUTED;
            }
            // Post-commit only: a committed trade may notify; a failed one
            // never reaches this line. Notification failure must not fail
            // the trade — it is best-effort.
            notifyTradeQuietly(result, userId);
            return result;
        } catch (RuntimeException e) {
            synchronized (entry) {
                entry.state = QuoteState.FAILED;
            }
            throw e;
        }
    }

    private void verifyPricesFresh(TradeQuote q) {
        List<String> symbols = new ArrayList<>();
        if (!CASH.equalsIgnoreCase(q.getFromSymbol())) symbols.add(q.getFromSymbol());
        if (!CASH.equalsIgnoreCase(q.getToSymbol())) symbols.add(q.getToSymbol());
        if (symbols.isEmpty()) return;

        Map<String, CoinPrice> fresh;
        try {
            fresh = marketService.getPrices(symbols);
        } catch (Exception e) {
            throw new PriceChangedException("Could not verify current market prices — request a new quote");
        }
        for (String sym : symbols) {
            BigDecimal oldPrice = q.getPriceSnapshot().get(sym);
            CoinPrice p = fresh.get(sym);
            if (oldPrice == null || p == null || p.priceUsd() == null
                    || p.priceUsd().signum() <= 0) {
                throw new PriceChangedException(
                        "Price for " + sym + " is unavailable — request a new quote");
            }
            BigDecimal drift = p.priceUsd().subtract(oldPrice).abs()
                    .divide(oldPrice, 10, RoundingMode.HALF_UP);
            if (drift.compareTo(PRICE_TOLERANCE) > 0) {
                throw new PriceChangedException(
                        sym + " price moved " + drift.multiply(BigDecimal.valueOf(100))
                                .setScale(2, RoundingMode.HALF_UP) + "% since the quote"
                                + " — request a new quote");
            }
        }
    }

    private TradeResult executeInTransaction(TradeQuote q, long userId) {
        TradeOrder o = q.getOrder();
        String tradeGroup = UUID.randomUUID().toString();
        Instant now = clock.instant();

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                // Lock the wallet row — serializes every trade on this wallet.
                Wallet wallet = walletDAO.findByIdForUpdate(conn, o.getWalletId())
                        .orElseThrow(() -> new ValidationException("Wallet not found"));
                if (wallet.getUserId() != userId) {
                    throw new AccessDeniedException("You do not own this wallet");
                }
                if (wallet.getStatus() != Wallet.WalletStatus.ACTIVE) {
                    throw new ValidationException("Wallet is not active");
                }

                TradeResult result = switch (o.getType()) {
                    case BUY -> execBuy(conn, q, wallet, userId, tradeGroup, now);
                    case SELL -> execSell(conn, q, wallet, userId, tradeGroup, now);
                    case SWAP -> execSwap(conn, q, wallet, userId, tradeGroup, now);
                };

                auditDAO.log(conn, userId, SessionManager.currentUser().getUsername(),
                        "TRADE_" + o.getType().name(), "wallet", o.getWalletId(),
                        "{\"group\":\"" + tradeGroup + "\",\"quote\":\"" + q.getQuoteId()
                                + "\",\"from\":\"" + q.getFromSymbol() + "\",\"to\":\""
                                + q.getToSymbol() + "\",\"fee\":\"" + q.getFeeUsd() + "\"}",
                        AuditMeta.LOCAL_IP);

                conn.commit();
                recordSnapshotQuietly();
                return result;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Trade execution failed", e);
        }
    }

    // ---------- BUY: USD → crypto ----------

    private TradeResult execBuy(Connection conn, TradeQuote q, Wallet wallet,
                                long userId, String group, Instant now) {
        Cryptocurrency usd = requireCoin(CASH);
        Cryptocurrency to = requireCoin(q.getToSymbol());

        // Debit USD cash (locked read; wallet row lock already serializes).
        AssetHolding cash = assetDAO.findAssetForUpdate(conn, wallet.getId(), usd.getId()).orElse(null);
        BigDecimal cashQty = cash != null ? cash.getQuantity() : BigDecimal.ZERO;
        if (cashQty.compareTo(q.getUsdDebit()) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient USD balance: available " + cashQty.stripTrailingZeros().toPlainString()
                            + ", required " + q.getUsdDebit().stripTrailingZeros().toPlainString());
        }
        BigDecimal newCashQty = cashQty.subtract(q.getUsdDebit());
        // USD invested tracks quantity 1:1 so avg buy price stays exactly 1.
        assetDAO.updateAssetInTx(conn, wallet.getId(), usd.getId(),
                newCashQty, newCashQty.setScale(MONEY_SCALE, RoundingMode.HALF_UP));

        // Credit crypto: cost basis = total USD paid including the trading fee
        // (usdDebit covers both modes — USD-mode debit = amount in, coin-mode
        // debit = gross + fee). Fee is never double-counted: it is inside the
        // debit, not added again.
        BigDecimal assetCost = q.getUsdDebit();
        AssetHolding dst = assetDAO.findAssetForUpdate(conn, wallet.getId(), to.getId()).orElse(null);
        BigDecimal newQty = (dst != null ? dst.getQuantity() : BigDecimal.ZERO).add(q.getDestQuantity());
        BigDecimal newInvested = (dst != null ? dst.getTotalInvested() : BigDecimal.ZERO)
                .add(assetCost).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        assetDAO.upsertAssetInTx(conn, wallet.getId(), to.getId(), newQty, newInvested);

        Transaction tx = buildTx(userId, wallet.getId(), to.getId(), "BUY", q,
                group, now,
                "Buy " + q.getDestQuantity().stripTrailingZeros().toPlainString()
                        + " " + to.getSymbol() + " @ " + q.getToPriceUsd().toPlainString(),
                "{\"trade_group\":\"" + group + "\",\"quote_id\":\"" + q.getQuoteId()
                        + "\",\"usd_debit\":\"" + q.getUsdDebit() + "\"}");
        txDAO.insert(conn, tx);

        TradeResult r = buildResult(q, group, now, null);
        r.setPrimaryTransactionId(tx.getId());
        return r;
    }

    // ---------- SELL: crypto → USD ----------

    private TradeResult execSell(Connection conn, TradeQuote q, Wallet wallet,
                                 long userId, String group, Instant now) {
        Cryptocurrency from = requireCoin(q.getFromSymbol());
        Cryptocurrency usd = requireCoin(CASH);

        AssetHolding src = assetDAO.findAssetForUpdate(conn, wallet.getId(), from.getId()).orElse(null);
        BigDecimal avail = src != null ? src.getQuantity() : BigDecimal.ZERO;
        if (avail.compareTo(q.getSourceQuantity()) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient " + from.getSymbol() + " balance: available "
                            + avail.stripTrailingZeros().toPlainString()
                            + ", requested " + q.getSourceQuantity().stripTrailingZeros().toPlainString());
        }

        // Proportional cost-basis reduction.
        BigDecimal avgBuy = src.getAvgBuyPrice() != null ? src.getAvgBuyPrice() : BigDecimal.ZERO;
        BigDecimal investedOut = q.getSourceQuantity().multiply(avgBuy)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal newQty = avail.subtract(q.getSourceQuantity());
        BigDecimal newInvested = newQty.signum() == 0 ? BigDecimal.ZERO
                : src.getTotalInvested().subtract(investedOut).max(BigDecimal.ZERO)
                        .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        assetDAO.updateAssetInTx(conn, wallet.getId(), from.getId(), newQty, newInvested);

        // Credit USD net proceeds.
        AssetHolding cash = assetDAO.findAssetForUpdate(conn, wallet.getId(), usd.getId()).orElse(null);
        BigDecimal cashQty = cash != null ? cash.getQuantity() : BigDecimal.ZERO;
        BigDecimal newCashQty = cashQty.add(q.getUsdCredit());
        assetDAO.upsertAssetInTx(conn, wallet.getId(), usd.getId(),
                newCashQty, newCashQty.setScale(MONEY_SCALE, RoundingMode.HALF_UP));

        // Realized P/L computed HERE from the locked row's cost basis and the
        // actual net proceeds — never the stale quote-time estimate. If the
        // position changed between quote and execution (another trade), the
        // locked avg_buy_price/total_invested is the truth.
        BigDecimal realizedPl = q.getNetUsd().subtract(investedOut)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);

        Transaction sellTx = buildTx(userId, wallet.getId(), from.getId(), "SELL", q,
                group, now,
                "Sell " + q.getSourceQuantity().stripTrailingZeros().toPlainString()
                        + " " + from.getSymbol() + " @ " + q.getFromPriceUsd().toPlainString(),
                "{\"trade_group\":\"" + group + "\",\"quote_id\":\"" + q.getQuoteId()
                        + "\",\"usd_credit\":\"" + q.getUsdCredit()
                        + "\",\"realized_pl_usd\":\"" + realizedPl + "\"}");
        txDAO.insert(conn, sellTx);

        TradeResult r = buildResult(q, group, now, realizedPl);
        r.setPrimaryTransactionId(sellTx.getId());
        return r;
    }

    // ---------- SWAP: crypto → crypto ----------

    private TradeResult execSwap(Connection conn, TradeQuote q, Wallet wallet,
                                 long userId, String group, Instant now) {
        Cryptocurrency from = requireCoin(q.getFromSymbol());
        Cryptocurrency to = requireCoin(q.getToSymbol());

        // Debit source (proportional cost basis out).
        AssetHolding src = assetDAO.findAssetForUpdate(conn, wallet.getId(), from.getId()).orElse(null);
        BigDecimal avail = src != null ? src.getQuantity() : BigDecimal.ZERO;
        if (avail.compareTo(q.getSourceQuantity()) < 0) {
            throw new InsufficientFundsException(
                    "Insufficient " + from.getSymbol() + " balance: available "
                            + avail.stripTrailingZeros().toPlainString()
                            + ", requested " + q.getSourceQuantity().stripTrailingZeros().toPlainString());
        }
        BigDecimal avgBuy = src.getAvgBuyPrice() != null ? src.getAvgBuyPrice() : BigDecimal.ZERO;
        BigDecimal investedOut = q.getSourceQuantity().multiply(avgBuy)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        BigDecimal newSrcQty = avail.subtract(q.getSourceQuantity());
        BigDecimal newSrcInvested = newSrcQty.signum() == 0 ? BigDecimal.ZERO
                : src.getTotalInvested().subtract(investedOut).max(BigDecimal.ZERO)
                        .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        assetDAO.updateAssetInTx(conn, wallet.getId(), from.getId(), newSrcQty, newSrcInvested);

        // Credit destination: cost basis = net USD value of the swap.
        AssetHolding dst = assetDAO.findAssetForUpdate(conn, wallet.getId(), to.getId()).orElse(null);
        BigDecimal newDstQty = (dst != null ? dst.getQuantity() : BigDecimal.ZERO).add(q.getDestQuantity());
        BigDecimal newDstInvested = (dst != null ? dst.getTotalInvested() : BigDecimal.ZERO)
                .add(q.getNetUsd()).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
        assetDAO.upsertAssetInTx(conn, wallet.getId(), to.getId(), newDstQty, newDstInvested);

        // Both legs share the trade group; fee rides on the buy leg.
        // Realized P/L on the source leg: net swap value − cost basis removed −
        // (fee already deducted inside netUsd). Destination leg gets fresh
        // cost basis = netUsd, so the swap's economic P/L lands here only —
        // no double counting across legs.
        BigDecimal swapRealizedPl = q.getNetUsd().subtract(investedOut)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);

        Transaction sellLeg = buildTx(userId, wallet.getId(), from.getId(), "SWAP_SELL", q,
                group, now,
                "Swap " + q.getSourceQuantity().stripTrailingZeros().toPlainString()
                        + " " + from.getSymbol() + " → " + to.getSymbol(),
                "{\"trade_group\":\"" + group + "\",\"quote_id\":\"" + q.getQuoteId()
                        + "\",\"counter_crypto_id\":" + to.getId()
                        + ",\"realized_pl_usd\":\"" + swapRealizedPl + "\"}");
        sellLeg.setCounterCryptoId(to.getId());
        txDAO.insert(conn, sellLeg);

        Transaction buyLeg = buildTx(userId, wallet.getId(), to.getId(), "SWAP_BUY", q,
                group, now,
                "Swap → " + q.getDestQuantity().stripTrailingZeros().toPlainString()
                        + " " + to.getSymbol() + " @ " + q.getToPriceUsd().toPlainString(),
                "{\"trade_group\":\"" + group + "\",\"quote_id\":\"" + q.getQuoteId()
                        + "\",\"counter_crypto_id\":" + from.getId() + "}");
        buyLeg.setCounterCryptoId(from.getId());
        txDAO.insert(conn, buyLeg);

        TradeResult r = buildResult(q, group, now, null);
        r.setPrimaryTransactionId(sellLeg.getId());
        return r;
    }

    // ---------- helpers ----------

    /** Best-effort portfolio snapshot after a committed trade. */
    private void recordSnapshotQuietly() {
        if (snapshotService == null) return;
        try {
            snapshotService.recordSnapshot();
        } catch (Exception ignored) { /* snapshots must never fail a trade */ }
    }

    /**
     * Best-effort trade notification after commit. Never throws — a
     * notification failure must not alter the already-committed trade.
     */
    private void notifyTradeQuietly(TradeResult r, long userId) {
        if (notificationService == null || r == null) return;
        try {
            String title = switch (r.getType()) {
                case BUY -> "Buy executed";
                case SELL -> "Sell executed";
                case SWAP -> "Swap executed";
            };
            String detail = switch (r.getType()) {
                case BUY -> r.getDestQuantity().stripTrailingZeros().toPlainString()
                        + " " + r.getToSymbol() + " purchased";
                case SELL -> r.getSourceQuantity().stripTrailingZeros().toPlainString()
                        + " " + r.getFromSymbol() + " sold";
                case SWAP -> r.getSourceQuantity().stripTrailingZeros().toPlainString()
                        + " " + r.getFromSymbol() + " → " + r.getToSymbol();
            };
            String money = r.getGrossUsd() != null
                    ? " — $" + r.getGrossUsd().setScale(2, RoundingMode.HALF_UP).toPlainString()
                    : "";
            notificationService.notify(userId,
                    com.cryptovault.model.Notification.Type.TRANSACTION,
                    title, detail + money, r.getPrimaryTransactionId());
        } catch (Exception e) {
            System.err.println("Trade notification failed (trade already committed): "
                    + e.getMessage());
        }
    }

    private TradeResult buildResult(TradeQuote q, String group, Instant now,
                                    BigDecimal realizedPl) {
        TradeResult r = new TradeResult();
        r.setTradeGroupId(group);
        r.setQuoteId(q.getQuoteId());
        r.setType(q.getOrder().getType());
        r.setWalletId(q.getOrder().getWalletId());
        r.setFromSymbol(q.getFromSymbol());
        r.setToSymbol(q.getToSymbol());
        r.setSourceQuantity(q.getSourceQuantity());
        r.setDestQuantity(q.getDestQuantity());
        r.setExecutionPriceUsd(
                q.getOrder().getType() == TradeOrder.Type.BUY ? q.getToPriceUsd() : q.getFromPriceUsd());
        r.setGrossUsd(q.getGrossUsd());
        r.setFeeUsd(q.getFeeUsd());
        r.setNetUsd(q.getNetUsd());
        r.setRealizedPlUsd(realizedPl);
        r.setExecutedAt(now);
        return r;
    }

    private Transaction buildTx(long userId, long walletId, long cryptoId, String type,
                                TradeQuote q, String group, Instant now,
                                String description, String metadataJson) {
        Transaction t = new Transaction();
        t.setTransactionUuid(UUID.randomUUID().toString());
        t.setUserId(userId);
        t.setWalletId(walletId);
        t.setCryptoId(cryptoId);
        t.setType(type);
        t.setQuantity(type.endsWith("BUY") || type.equals("BUY")
                ? q.getDestQuantity() : q.getSourceQuantity());
        t.setPricePerUnit(type.endsWith("BUY") || type.equals("BUY")
                ? q.getToPriceUsd() : q.getFromPriceUsd());
        t.setTotalAmount(q.getGrossUsd());
        // Fee recorded once per trade — on the leg that "receives" value.
        boolean feeLeg = type.equals("BUY") || type.equals("SELL") || type.equals("SWAP_BUY");
        t.setFeeAmount(feeLeg ? q.getFeeUsd() : BigDecimal.ZERO);
        t.setFeeCurrency("USD");
        t.setStatus("COMPLETED");
        t.setDemo(true);
        t.setDescription(description);
        t.setMetadataJson(metadataJson);
        return t;
    }

    private void purgeExpiredQuotes() {
        if (quotes.size() < 500) return;
        Instant now = clock.instant();
        quotes.entrySet().removeIf(e ->
                e.getValue().state != QuoteState.NEW || now.isAfter(e.getValue().quote.getExpiresAt()));
    }

    // ---------- shared ----------

    private long currentUserId() {
        Authorization.requireAuthenticated();
        return SessionManager.currentUser().getId();
    }

    private Wallet ownedWallet(long walletId, long userId) {
        Wallet w = walletDAO.findById(walletId)
                .orElseThrow(() -> new ValidationException("Wallet not found"));
        if (w.getUserId() != userId) {
            throw new AccessDeniedException("You do not own this wallet");
        }
        return w;
    }

    private AssetHolding assetOf(long walletId, long cryptoId) {
        return assetDAO.findByWalletId(walletId).stream()
                .filter(h -> h.getCryptoId() == cryptoId)
                .findFirst().orElse(null);
    }

    private BigDecimal requirePrice(String symbol) {
        Map<String, CoinPrice> prices;
        try {
            prices = marketService.getPrices(List.of(symbol));
        } catch (Exception e) {
            throw new ValidationException("Market price unavailable for " + symbol);
        }
        CoinPrice p = prices.get(symbol.toUpperCase());
        if (p == null || p.priceUsd() == null || p.priceUsd().signum() <= 0) {
            throw new ValidationException("Market price unavailable for " + symbol);
        }
        return p.priceUsd();
    }

    private Cryptocurrency requireCoin(String symbol) {
        Cryptocurrency c = resolveCoin(symbol);
        if (c == null) throw new ValidationException("Unknown cryptocurrency: " + symbol);
        return c;
    }

    private Cryptocurrency resolveCoin(String symbol) {
        if (symbol == null || symbol.isBlank()) return null;
        String upper = symbol.trim().toUpperCase();
        for (Cryptocurrency c : cryptoDAO.findAll()) {
            if (upper.equals(c.getSymbol() != null ? c.getSymbol().toUpperCase() : null)
                    || symbol.trim().equalsIgnoreCase(c.getGeckoId())) {
                return c;
            }
        }
        return null;
    }
}
