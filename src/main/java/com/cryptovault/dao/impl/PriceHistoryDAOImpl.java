package com.cryptovault.dao.impl;

import com.cryptovault.dao.PriceHistoryDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.CoinPrice;
import com.cryptovault.model.Cryptocurrency;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

public class PriceHistoryDAOImpl implements PriceHistoryDAO {

    @Override
    public Map<String, CoinPrice> latestPricesBySymbol() {
        // Latest row per crypto via MAX(recorded_at) join.
        String sql = """
                SELECT c.symbol, ph.price_usd, ph.change_24h_pct, ph.market_cap_usd, ph.recorded_at
                FROM price_history ph
                JOIN cryptocurrencies c ON ph.crypto_id = c.id
                JOIN (
                    SELECT crypto_id, MAX(recorded_at) AS max_ts
                    FROM price_history GROUP BY crypto_id
                ) latest ON ph.crypto_id = latest.crypto_id AND ph.recorded_at = latest.max_ts
                """;
        Map<String, CoinPrice> out = new HashMap<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Timestamp ts = rs.getTimestamp("recorded_at");
                CoinPrice p = new CoinPrice(
                        rs.getString("symbol"), null,
                        rs.getBigDecimal("price_usd"),
                        rs.getBigDecimal("change_24h_pct"),
                        rs.getBigDecimal("market_cap_usd"),
                        ts != null ? ts.toInstant() : Instant.now());
                out.put(rs.getString("symbol").toUpperCase(), p);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load price history", e);
        }
        return out;
    }

    @Override
    public void recordSnapshot(Map<String, CoinPrice> prices, Map<String, Cryptocurrency> bySymbol) {
        if (prices == null || prices.isEmpty() || bySymbol == null) return;
        String sql = "INSERT INTO price_history (crypto_id, price_usd, market_cap_usd, change_24h_pct) " +
                     "VALUES (?, ?, ?, ?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (CoinPrice p : prices.values()) {
                Cryptocurrency c = bySymbol.get(p.symbol());
                if (c == null) continue;
                ps.setLong(1, c.getId());
                ps.setBigDecimal(2, p.priceUsd());
                ps.setBigDecimal(3, p.marketCapUsd());
                ps.setBigDecimal(4, p.change24hPct());
                ps.addBatch();
            }
            ps.executeBatch();
        } catch (SQLException e) {
            // Snapshot failure must never break the dashboard — log-free best effort.
            System.err.println("price_history snapshot failed: " + e.getMessage());
        }
    }
}
