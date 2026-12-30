package com.cryptovault.dao.impl;

import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Cryptocurrency;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class CryptoDAOImpl implements CryptoDAO {

    private static final String COLUMNS =
            "id, symbol, name, gecko_id, logo_url, is_active, is_featured, sort_order";

    @Override
    public List<Cryptocurrency> findAll() {
        return query("SELECT " + COLUMNS + " FROM cryptocurrencies ORDER BY sort_order, symbol", null);
    }

    @Override
    public List<Cryptocurrency> findActive() {
        return query("SELECT " + COLUMNS + " FROM cryptocurrencies " +
                     "WHERE is_active = 1 ORDER BY sort_order, symbol", null);
    }

    private List<Cryptocurrency> query(String sql, Object param) {
        List<Cryptocurrency> out = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(map(rs));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load cryptocurrencies", e);
        }
        return out;
    }

    private Cryptocurrency map(ResultSet rs) throws SQLException {
        Cryptocurrency c = new Cryptocurrency();
        c.setId(rs.getLong("id"));
        c.setSymbol(rs.getString("symbol"));
        c.setName(rs.getString("name"));
        c.setGeckoId(rs.getString("gecko_id"));
        c.setLogoUrl(rs.getString("logo_url"));
        c.setActive(rs.getBoolean("is_active"));
        c.setFeatured(rs.getBoolean("is_featured"));
        c.setSortOrder(rs.getInt("sort_order"));
        return c;
    }
}
