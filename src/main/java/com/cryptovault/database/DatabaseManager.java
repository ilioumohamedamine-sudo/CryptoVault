package com.cryptovault.database;

import com.cryptovault.config.AppConfig;
import org.mariadb.jdbc.MariaDbDataSource;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Lightweight JDBC connection manager backed by a MariaDB connection pool
 * ({@link MariaDbDataSource} is itself a pooled datasource).
 */
public final class DatabaseManager {

    private static volatile MariaDbDataSource dataSource;

    private DatabaseManager() {
    }

    public static synchronized MariaDbDataSource getDataSource() {
        if (dataSource == null) {
            MariaDbDataSource ds = new MariaDbDataSource();
            try {
                ds.setUrl(AppConfig.jdbcUrl());
                ds.setUser(AppConfig.dbUser());
                ds.setPassword(AppConfig.dbPassword());
                ds.setLoginTimeout(10);
            } catch (SQLException e) {
                throw new IllegalStateException("Failed to configure MariaDB datasource", e);
            }
            dataSource = ds;
        }
        return dataSource;
    }

    public static Connection getConnection() throws SQLException {
        return getDataSource().getConnection();
    }

    /**
     * Verifies connectivity and reports basic server metadata.
     */
    public static ConnectionInfo testConnection() throws SQLException {
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            conn.commit();
            try (var stmt = conn.createStatement();
                 var rs = stmt.executeQuery("SELECT VERSION()")) {
                rs.next();
                return new ConnectionInfo(
                        rs.getString(1),
                        conn.getMetaData().getDatabaseProductName(),
                        "OK");
            }
        }
    }

    public record ConnectionInfo(String serverVersion, String productName, String status) {
        @Override
        public String toString() {
            return productName + " " + serverVersion + " — status " + status;
        }
    }
}
