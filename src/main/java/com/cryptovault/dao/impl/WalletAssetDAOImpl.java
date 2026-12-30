package com.cryptovault.dao.impl;

import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AssetHolding;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class WalletAssetDAOImpl implements WalletAssetDAO {

    /**
     * Aggregates wallet_assets across the user's ACTIVE wallets, joined to
     * crypto metadata. Quantities and invested totals are summed per crypto
     * with weighted average buy price. Strictly scoped by w.user_id = ?.
     */
    @Override
    public List<AssetHolding> findHoldingsByUser(long userId) {
        // First pass: raw rows per (wallet, crypto); aggregate in Java to
        // keep weighted-average math in BigDecimal and SQL simple.
        String sql = """
                SELECT c.id AS crypto_id, c.symbol, c.name, c.gecko_id, c.logo_url,
                       wa.quantity, wa.avg_buy_price, wa.total_invested
                FROM wallet_assets wa
                JOIN wallets w ON wa.wallet_id = w.id
                JOIN cryptocurrencies c ON wa.crypto_id = c.id
                WHERE w.user_id = ?
                  AND w.status = 'ACTIVE'
                  AND wa.quantity > 0
                ORDER BY c.symbol
                """;

        Map<Long, AssetHolding> byCrypto = new LinkedHashMap<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long cryptoId = rs.getLong("crypto_id");
                    String symbol = rs.getString("symbol");
                    String name = rs.getString("name");
                    String geckoId = rs.getString("gecko_id");
                    String logoUrl = rs.getString("logo_url");
                    BigDecimal qty = rs.getBigDecimal("quantity");
                    BigDecimal invested = rs.getBigDecimal("total_invested");

                    AssetHolding h = byCrypto.computeIfAbsent(cryptoId, id -> {
                        AssetHolding a = new AssetHolding();
                        a.setCryptoId(id);
                        a.setSymbol(symbol);
                        a.setName(name);
                        a.setGeckoId(geckoId);
                        a.setLogoUrl(logoUrl);
                        a.setQuantity(BigDecimal.ZERO);
                        a.setTotalInvested(BigDecimal.ZERO);
                        return a;
                    });

                    BigDecimal newQty = h.getQuantity().add(qty);
                    BigDecimal newInvested = h.getTotalInvested().add(invested);
                    h.setQuantity(newQty);
                    h.setTotalInvested(newInvested);
                    // Weighted average buy price across wallets.
                    h.setAvgBuyPrice(newQty.signum() > 0
                            ? newInvested.divide(newQty, 8, java.math.RoundingMode.HALF_UP)
                            : BigDecimal.ZERO);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load holdings", e);
        }
        return new ArrayList<>(byCrypto.values());
    }

    private static final String WALLET_ROW_SQL = """
            SELECT wa.crypto_id, c.symbol, c.name, c.gecko_id, c.logo_url,
                   wa.quantity, wa.avg_buy_price, wa.total_invested
            FROM wallet_assets wa
            JOIN cryptocurrencies c ON wa.crypto_id = c.id
            WHERE wa.wallet_id = ? AND wa.quantity > 0
            ORDER BY c.symbol
            """;

    @Override
    public List<AssetHolding> findByWalletId(long walletId) {
        List<AssetHolding> out = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(WALLET_ROW_SQL)) {
            ps.setLong(1, walletId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load wallet assets", e);
        }
        return out;
    }

    @Override
    public int countDistinctCryptoByWallet(long walletId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT COUNT(*) FROM wallet_assets WHERE wallet_id = ? AND quantity > 0")) {
            ps.setLong(1, walletId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to count wallet assets", e);
        }
    }

    @Override
    public boolean hasPositiveBalance(long walletId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT 1 FROM wallet_assets WHERE wallet_id = ? AND quantity > 0 LIMIT 1")) {
            ps.setLong(1, walletId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to check wallet balance", e);
        }
    }

    @Override
    public Optional<AssetHolding> findAssetForUpdate(Connection conn, long walletId, long cryptoId) {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT wa.crypto_id, c.symbol, c.name, c.gecko_id, c.logo_url, " +
                "       wa.quantity, wa.avg_buy_price, wa.total_invested " +
                "FROM wallet_assets wa JOIN cryptocurrencies c ON wa.crypto_id = c.id " +
                "WHERE wa.wallet_id = ? AND wa.crypto_id = ? FOR UPDATE")) {
            ps.setLong(1, walletId);
            ps.setLong(2, cryptoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Asset lock failed", e);
        }
    }

    @Override
    public void updateAssetInTx(Connection conn, long walletId, long cryptoId,
                                BigDecimal quantity, BigDecimal totalInvested) {
        BigDecimal avg = quantity.signum() > 0
                ? totalInvested.divide(quantity, 8, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE wallet_assets SET quantity = ?, total_invested = ?, avg_buy_price = ? " +
                "WHERE wallet_id = ? AND crypto_id = ?")) {
            ps.setBigDecimal(1, quantity);
            ps.setBigDecimal(2, totalInvested);
            ps.setBigDecimal(3, avg);
            ps.setLong(4, walletId);
            ps.setLong(5, cryptoId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to update asset balance", e);
        }
    }

    @Override
    public void upsertAssetInTx(Connection conn, long walletId, long cryptoId,
                                BigDecimal quantity, BigDecimal totalInvested) {
        BigDecimal avg = quantity.signum() > 0
                ? totalInvested.divide(quantity, 8, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        String sql = """
                INSERT INTO wallet_assets (wallet_id, crypto_id, quantity, avg_buy_price, total_invested)
                VALUES (?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    quantity = VALUES(quantity),
                    total_invested = VALUES(total_invested),
                    avg_buy_price = VALUES(avg_buy_price)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, walletId);
            ps.setLong(2, cryptoId);
            ps.setBigDecimal(3, quantity);
            ps.setBigDecimal(4, avg);
            ps.setBigDecimal(5, totalInvested);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to upsert asset balance", e);
        }
    }

    private AssetHolding mapRow(ResultSet rs) throws SQLException {
        AssetHolding h = new AssetHolding();
        h.setCryptoId(rs.getLong("crypto_id"));
        h.setSymbol(rs.getString("symbol"));
        h.setName(rs.getString("name"));
        h.setGeckoId(rs.getString("gecko_id"));
        h.setLogoUrl(rs.getString("logo_url"));
        h.setQuantity(rs.getBigDecimal("quantity"));
        h.setAvgBuyPrice(rs.getBigDecimal("avg_buy_price"));
        h.setTotalInvested(rs.getBigDecimal("total_invested"));
        return h;
    }
}
