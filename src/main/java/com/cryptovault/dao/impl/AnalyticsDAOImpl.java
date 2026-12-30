package com.cryptovault.dao.impl;

import com.cryptovault.dao.AnalyticsDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.AnalyticsHoldingRow;
import com.cryptovault.model.PortfolioSnapshot;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class AnalyticsDAOImpl implements AnalyticsDAO {

    // ---------- snapshots ----------

    @Override
    public void insertSnapshot(long userId, BigDecimal totalValueUsd,
                               BigDecimal investedUsd, int assetCount) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO portfolio_snapshots (user_id, total_value_usd, invested_usd, asset_count) "
                             + "VALUES (?, ?, ?, ?)")) {
            ps.setLong(1, userId);
            ps.setBigDecimal(2, totalValueUsd);
            ps.setBigDecimal(3, investedUsd);
            ps.setInt(4, assetCount);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to record portfolio snapshot", e);
        }
    }

    @Override
    public List<PortfolioSnapshot> findSnapshotsSince(long userId, LocalDateTime since) {
        String sql = "SELECT * FROM portfolio_snapshots WHERE user_id = ? AND recorded_at >= ? "
                + "ORDER BY recorded_at ASC, id ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setTimestamp(2, Timestamp.valueOf(since));
            return readSnapshots(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load snapshots", e);
        }
    }

    @Override
    public List<PortfolioSnapshot> findSnapshotsByUser(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT * FROM portfolio_snapshots WHERE user_id = ? "
                             + "ORDER BY recorded_at ASC, id ASC")) {
            ps.setLong(1, userId);
            return readSnapshots(ps);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load snapshots", e);
        }
    }

    @Override
    public PortfolioSnapshot latestSnapshot(long userId) {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT * FROM portfolio_snapshots WHERE user_id = ? "
                             + "ORDER BY recorded_at DESC, id DESC LIMIT 1")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapSnapshot(rs) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load latest snapshot", e);
        }
    }

    private List<PortfolioSnapshot> readSnapshots(PreparedStatement ps) throws SQLException {
        List<PortfolioSnapshot> out = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(mapSnapshot(rs));
        }
        return out;
    }

    private PortfolioSnapshot mapSnapshot(ResultSet rs) throws SQLException {
        PortfolioSnapshot s = new PortfolioSnapshot();
        s.setId(rs.getLong("id"));
        s.setUserId(rs.getLong("user_id"));
        s.setTotalValueUsd(rs.getBigDecimal("total_value_usd"));
        s.setInvestedUsd(rs.getBigDecimal("invested_usd"));
        s.setAssetCount(rs.getInt("asset_count"));
        Timestamp ts = rs.getTimestamp("recorded_at");
        s.setRecordedAt(ts != null ? ts.toLocalDateTime() : null);
        return s;
    }

    // ---------- holdings ----------

    @Override
    public List<AnalyticsHoldingRow> findHoldingRowsByUser(long userId) {
        // Single query — no N+1. Prices are applied in the service layer.
        String sql = """
                SELECT w.id AS wallet_id, w.name AS wallet_name,
                       c.id AS crypto_id, c.symbol, c.name,
                       wa.quantity, wa.avg_buy_price, wa.total_invested
                FROM wallet_assets wa
                JOIN wallets w ON wa.wallet_id = w.id
                JOIN cryptocurrencies c ON wa.crypto_id = c.id
                WHERE w.user_id = ? AND w.status = 'ACTIVE' AND wa.quantity > 0
                ORDER BY w.id, c.symbol
                """;
        List<AnalyticsHoldingRow> out = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    AnalyticsHoldingRow r = new AnalyticsHoldingRow();
                    r.setWalletId(rs.getLong("wallet_id"));
                    r.setWalletName(rs.getString("wallet_name"));
                    r.setCryptoId(rs.getLong("crypto_id"));
                    r.setSymbol(rs.getString("symbol"));
                    r.setName(rs.getString("name"));
                    r.setQuantity(rs.getBigDecimal("quantity"));
                    r.setAvgBuyPrice(rs.getBigDecimal("avg_buy_price"));
                    r.setTotalInvested(rs.getBigDecimal("total_invested"));
                    out.add(r);
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load holding rows", e);
        }
        return out;
    }

    // ---------- price history ----------

    @Override
    public List<double[]> priceSeriesBySymbol(String symbol, LocalDateTime from, LocalDateTime to) {
        String sql = """
                SELECT ph.recorded_at, ph.price_usd
                FROM price_history ph
                JOIN cryptocurrencies c ON ph.crypto_id = c.id
                WHERE c.symbol = ? AND ph.recorded_at >= ? AND ph.recorded_at <= ?
                ORDER BY ph.recorded_at ASC
                """;
        List<double[]> out = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, symbol);
            ps.setTimestamp(2, Timestamp.valueOf(from));
            ps.setTimestamp(3, Timestamp.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp ts = rs.getTimestamp("recorded_at");
                    out.add(new double[]{ts.getTime(), rs.getBigDecimal("price_usd").doubleValue()});
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load BTC price history", e);
        }
        return out;
    }
}
