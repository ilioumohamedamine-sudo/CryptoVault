-- ============================================================================
-- Migration 007 — USD cash asset for the trading engine (Phase 7)
--
-- Rationale: wallet_assets.crypto_id must reference cryptocurrencies, and the
-- schema has no separate cash-balance table. Rather than alter constraints,
-- we seed a USD row in `cryptocurrencies` (gecko_id NULL → excluded from all
-- CoinGecko calls automatically) so USD balances live in wallet_assets like
-- any other asset, priced at a fixed $1.00 by MarketServiceImpl.
--
-- Safe to run multiple times (ON DUPLICATE KEY UPDATE).
-- ============================================================================

USE cryptovault_db;

INSERT INTO cryptocurrencies (symbol, name, gecko_id, logo_url, is_active, is_featured, sort_order)
VALUES ('USD', 'US Dollar (cash)', NULL, NULL, 1, 0, 0)
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    is_active = 1;
