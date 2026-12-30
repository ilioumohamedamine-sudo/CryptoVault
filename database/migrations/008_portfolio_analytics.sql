-- ============================================================================
-- Migration 008 — Portfolio Analytics & Intelligence (Phase 8)
--
-- 1) portfolio_snapshots: periodic user-scoped portfolio valuations used for
--    genuine historical performance (replaces reconstruction guesswork).
-- 2) investment_goals: user-private USD target goals with optional target date.
-- ============================================================================

USE cryptovault_db;

CREATE TABLE IF NOT EXISTS portfolio_snapshots (
    id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id          BIGINT UNSIGNED NOT NULL,
    total_value_usd  DECIMAL(30,8) NOT NULL,
    invested_usd     DECIMAL(30,8) NOT NULL DEFAULT 0,
    asset_count      INT NOT NULL DEFAULT 0,
    recorded_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_snapshot_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_snapshot_user_time (user_id, recorded_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS investment_goals (
    id                  BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id             BIGINT UNSIGNED NOT NULL,
    name                VARCHAR(120) NOT NULL,
    target_amount_usd   DECIMAL(30,8) NOT NULL,
    target_date         DATE NULL,
    achieved_notified   TINYINT(1) NOT NULL DEFAULT 0,
    created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                        ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT fk_goal_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_goal_user (user_id),
    CONSTRAINT chk_goal_target CHECK (target_amount_usd > 0)
) ENGINE=InnoDB;
