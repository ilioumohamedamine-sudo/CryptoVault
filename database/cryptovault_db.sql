-- ============================================================================
-- CryptoVault — MariaDB Schema
-- Database: cryptovault_db
-- Engine: InnoDB | Charset: utf8mb4
-- ============================================================================

CREATE DATABASE IF NOT EXISTS cryptovault_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE cryptovault_db;

-- ----------------------------------------------------------------------------
-- 1. USERS
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    username        VARCHAR(50)  NOT NULL,
    email           VARCHAR(150) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    full_name       VARCHAR(150) NULL,
    role            ENUM('USER','ADMIN') NOT NULL DEFAULT 'USER',
    status          ENUM('ACTIVE','SUSPENDED','PENDING') NOT NULL DEFAULT 'ACTIVE',
    avatar_url      VARCHAR(500) NULL,
    failed_login_attempts INT NOT NULL DEFAULT 0,
    locked_until    DATETIME NULL,
    last_login_at   DATETIME NULL,
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                    ON UPDATE CURRENT_TIMESTAMP,

    UNIQUE KEY uq_users_username (username),
    UNIQUE KEY uq_users_email (email),
    INDEX idx_users_role (role),
    INDEX idx_users_status (status)
) ENGINE=InnoDB;

-- ----------------------------------------------------------------------------
-- 2. WALLETS
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS wallets (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT UNSIGNED NOT NULL,
    name            VARCHAR(100) NOT NULL,
    wallet_type     ENUM('SPOT','STAKING','SAVINGS') NOT NULL DEFAULT 'SPOT',
    is_default      TINYINT(1) NOT NULL DEFAULT 0,
    status          ENUM('ACTIVE','ARCHIVED') NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                    ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,
    UNIQUE KEY uq_wallets_user_name (user_id, name),
    INDEX idx_wallets_user (user_id)
) ENGINE=InnoDB;

-- ----------------------------------------------------------------------------
-- 3. CRYPTOCURRENCIES
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS cryptocurrencies (
    id                  BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    symbol              VARCHAR(20)  NOT NULL,
    name                VARCHAR(100) NOT NULL,
    gecko_id            VARCHAR(60)  NULL,          -- CoinGecko coin id
    logo_url            VARCHAR(500) NULL,
    is_active           TINYINT(1) NOT NULL DEFAULT 1,
    is_featured         TINYINT(1) NOT NULL DEFAULT 0,
    sort_order          INT NOT NULL DEFAULT 0,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                        ON UPDATE CURRENT_TIMESTAMP,

    UNIQUE KEY uq_crypto_symbol (symbol),
    UNIQUE KEY uq_crypto_gecko (gecko_id),
    INDEX idx_crypto_active (is_active)
) ENGINE=InnoDB;

-- ----------------------------------------------------------------------------
-- 4. WALLET_ASSETS — balances per wallet per coin (quantities are DECIMAL)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS wallet_assets (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    wallet_id       BIGINT UNSIGNED NOT NULL,
    crypto_id       BIGINT UNSIGNED NOT NULL,
    quantity        DECIMAL(30,18) NOT NULL DEFAULT 0.000000000000000000,
    avg_buy_price   DECIMAL(30,8)  NOT NULL DEFAULT 0.00000000,
    total_invested  DECIMAL(30,8)  NOT NULL DEFAULT 0.00000000,
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                    ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_assets_wallet FOREIGN KEY (wallet_id)
        REFERENCES wallets(id) ON DELETE CASCADE,
    CONSTRAINT fk_assets_crypto FOREIGN KEY (crypto_id)
        REFERENCES cryptocurrencies(id) ON DELETE RESTRICT,
    UNIQUE KEY uq_assets_wallet_crypto (wallet_id, crypto_id),
    CONSTRAINT chk_assets_quantity CHECK (quantity >= 0),
    CONSTRAINT chk_assets_invested CHECK (total_invested >= 0)
) ENGINE=InnoDB;

-- ----------------------------------------------------------------------------
-- 5. TRANSACTIONS — every financial operation is recorded here
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS transactions (
    id                  BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    transaction_uuid    CHAR(36) NOT NULL,          -- UUID for idempotency
    user_id             BIGINT UNSIGNED NOT NULL,
    wallet_id           BIGINT UNSIGNED NOT NULL,
    crypto_id           BIGINT UNSIGNED NOT NULL,
    type                ENUM('DEPOSIT','WITHDRAW','BUY','SELL','SWAP_BUY','SWAP_SELL',
                              'RECEIVE','SEND','FEE','ADJUSTMENT') NOT NULL,
    counter_crypto_id   BIGINT UNSIGNED NULL,       -- second leg for SWAP
    quantity            DECIMAL(30,18) NOT NULL,
    price_per_unit      DECIMAL(30,8) NOT NULL DEFAULT 0.00000000,
    total_amount        DECIMAL(30,8) NOT NULL DEFAULT 0.00000000,
    fee_amount          DECIMAL(30,8) NOT NULL DEFAULT 0.00000000,
    fee_currency        VARCHAR(20) NOT NULL DEFAULT 'USD',
    status              ENUM('PENDING','COMPLETED','FAILED','CANCELLED') NOT NULL DEFAULT 'PENDING',
    is_demo             TINYINT(1) NOT NULL DEFAULT 1,  -- DEMO transactions only
    description         VARCHAR(500) NULL,
    metadata_json       JSON NULL,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                        ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_tx_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_tx_wallet FOREIGN KEY (wallet_id)
        REFERENCES wallets(id) ON DELETE RESTRICT,
    CONSTRAINT fk_tx_crypto FOREIGN KEY (crypto_id)
        REFERENCES cryptocurrencies(id) ON DELETE RESTRICT,
    CONSTRAINT fk_tx_counter_crypto FOREIGN KEY (counter_crypto_id)
        REFERENCES cryptocurrencies(id) ON DELETE SET NULL,
    UNIQUE KEY uq_tx_uuid (transaction_uuid),
    INDEX idx_tx_user (user_id),
    INDEX idx_tx_wallet (wallet_id),
    INDEX idx_tx_crypto (crypto_id),
    INDEX idx_tx_type (type),
    INDEX idx_tx_status (status),
    INDEX idx_tx_created (created_at),
    CONSTRAINT chk_tx_quantity CHECK (quantity > 0)
) ENGINE=InnoDB;

-- ----------------------------------------------------------------------------
-- 6. WATCHLIST
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS watchlist (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT UNSIGNED NOT NULL,
    crypto_id       BIGINT UNSIGNED NOT NULL,
    alert_price_up  DECIMAL(30,8) NULL,
    alert_price_down DECIMAL(30,8) NULL,
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_watch_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_watch_crypto FOREIGN KEY (crypto_id)
        REFERENCES cryptocurrencies(id) ON DELETE CASCADE,
    UNIQUE KEY uq_watch_user_crypto (user_id, crypto_id),
    INDEX idx_watch_user (user_id)
) ENGINE=InnoDB;

-- ----------------------------------------------------------------------------
-- 7. PRICE_HISTORY — cached market data points
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS price_history (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    crypto_id       BIGINT UNSIGNED NOT NULL,
    price_usd       DECIMAL(30,8) NOT NULL,
    market_cap_usd  DECIMAL(40,2) NULL,
    volume_24h_usd  DECIMAL(40,2) NULL,
    change_24h_pct  DECIMAL(10,4) NULL,
    recorded_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_price_crypto FOREIGN KEY (crypto_id)
        REFERENCES cryptocurrencies(id) ON DELETE CASCADE,
    INDEX idx_price_crypto_time (crypto_id, recorded_at)
) ENGINE=InnoDB;

-- ----------------------------------------------------------------------------
-- 8. NOTIFICATIONS
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS notifications (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id         BIGINT UNSIGNED NOT NULL,
    type            ENUM('TRANSACTION','PRICE_ALERT','PRICE_MOVEMENT','SYSTEM','SECURITY') NOT NULL,
    title           VARCHAR(200) NOT NULL,
    message         VARCHAR(1000) NOT NULL,
    reference_id    BIGINT UNSIGNED NULL,           -- transaction or crypto id
    is_read         TINYINT(1) NOT NULL DEFAULT 0,
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_notif_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_notif_user_read (user_id, is_read),
    INDEX idx_notif_created (created_at)
) ENGINE=InnoDB;

-- ----------------------------------------------------------------------------
-- 9. AUDIT_LOGS — admin/security audit trail
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS audit_logs (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    actor_user_id   BIGINT UNSIGNED NULL,
    actor_username  VARCHAR(50) NULL,
    action          VARCHAR(100) NOT NULL,          -- e.g. LOGIN, USER_SUSPEND
    entity_type     VARCHAR(50) NULL,               -- USER, WALLET, CRYPTO...
    entity_id       BIGINT UNSIGNED NULL,
    details_json    JSON NULL,
    ip_address      VARCHAR(45) NULL,
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_audit_actor FOREIGN KEY (actor_user_id)
        REFERENCES users(id) ON DELETE SET NULL,
    INDEX idx_audit_actor (actor_user_id),
    INDEX idx_audit_action (action),
    INDEX idx_audit_created (created_at)
) ENGINE=InnoDB;

-- ============================================================================
-- SEED DATA
-- ============================================================================

-- Cryptocurrencies catalogue
INSERT INTO cryptocurrencies (symbol, name, gecko_id, is_featured, sort_order) VALUES
('BTC', 'Bitcoin',     'bitcoin',      1, 1),
('ETH', 'Ethereum',    'ethereum',     1, 2),
('SOL', 'Solana',      'solana',       1, 3),
('BNB', 'BNB',         'binancecoin',  1, 4),
('XRP', 'XRP',         'ripple',       1, 5),
('ADA', 'Cardano',     'cardano',      1, 6),
('DOGE','Dogecoin',    'dogecoin',     1, 7),
('USDT','Tether',      'tether',       0, 8),
('LINK','Chainlink',   'chainlink',    0, 9),
('DOT', 'Polkadot',    'polkadot',     0, 10),
-- USD cash pseudo-asset (Phase 7 trading): gecko_id NULL keeps it out of
-- CoinGecko calls; MarketServiceImpl prices it at a fixed $1.00.
('USD', 'US Dollar (cash)', NULL,      0, 0)
ON DUPLICATE KEY UPDATE name = VALUES(name);

-- ============================================================================
-- INITIAL ADMIN — NO DEFAULT PASSWORD IS SHIPPED.
-- The seed creates an 'admin' user whose password hash is intentionally
-- invalid, so the account CANNOT log in until a password is set securely.
--
-- To create/reset an admin, use the bootstrap utility (prompts for password):
--   com.cryptovault.utils.AdminBootstrap <username> <email>
-- or manually:
--   UPDATE users SET password_hash='<bcrypt-hash>' WHERE username='admin';
-- ============================================================================
INSERT INTO users (username, email, password_hash, full_name, role, status)
SELECT 'admin', 'admin@cryptovault.local',
       'CHANGE_ME_BCRYPT_HASH', 'CryptoVault Admin', 'ADMIN', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE username = 'admin');
