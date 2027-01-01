# Changelog

All notable changes to CryptoVault are documented here.

## [1.0.0] — 2026

Initial release of the CryptoVault simulated cryptocurrency portfolio &
trading platform (JavaFX 21 + MariaDB, Dark/Gold theme).

### Added

- **Global search (Ctrl+K)** — search across pages, crypto assets and
  (for admins) users; `Ctrl+R` refreshes the current page.
- **Login quick access** — demo credentials box with one-click fill for
  demo and admin accounts.
- **Avatar support** — predefined avatar picker persisted via
  `users.avatar_url`, shown in header and profile.
- **Analytics benchmark selector** — compare portfolio performance against
  BTC, ETH or S&P 500 over the same selected window (7D/30D/90D/1Y/ALL),
  plus CSV export of the performance table.
- **Portfolio sparkline** — mini 30-day portfolio value chart on Home.
- **Ticker bar** — live-updating BTC/ETH/SOL prices in the header.
- **Admin audit filters** — action type, actor and date-range filters plus
  CSV export; CSV export for Transaction Monitor and User Management.
- **Demo data seeder** — historical portfolio snapshots, BTC/ETH/SOL price
  history, seeded holdings, notifications and multi-status users
  (ACTIVE / SUSPENDED / PENDING) for a realistic demo environment.
- **Demo market fallback** — realistic mock market data (prices, market
  caps, volumes) when the CoinGecko API is unavailable or rate-limited.

### Fixed

- **Dark-mode table regression** — all tables now style via the built-in
  `.table-view` selectors and override both `-fx-background` and
  `-fx-background-color`; scrollbars are dark-themed globally. Tables no
  longer revert to white after sorting, pagination or re-render.
- **Market data "N/A" values** — global market stats and per-coin
  market cap / volume now fall back to seeded demo data.
- **Flat analytics charts** — historical portfolio snapshots seeded for
  90+ days so performance charts and benchmark comparison render real
  curves.
- **Repetitive audit logs** — audit entries now carry realistic IP
  addresses and structured JSON details across all 16+ call sites
  (`AuditMeta`); the seeder and backfill populate varied actions
  (LOGIN_FAILED, TRADE_*, WALLET_*, USER_*, PASSWORD_*).
- **Benchmark window mismatch** — benchmark return is recomputed over the
  same [from, to] window as the performance chart.
- **Admin Transaction Monitor** — constrained column resize eliminates
  the inner horizontal scrollbar; `Virtual starting funds` shows an
  "Initial Grant" badge; transaction types are color-coded.
- **Admin User Management** — actions menu (Suspend/Activate, Edit name,
  Reset password) with audit logging for every mutation.

### Quality

- 281 automated tests passing (`mvn test`).
- Javadoc on core services (`AuthService`, `PortfolioService`,
  `MarketService`, `AdminService`, `TradingService`, `WalletService`,
  `PortfolioAnalyticsService`, `WatchlistService`, `NotificationService`,
  `TransactionHistoryService`, `WalletTransferService`, `InvestmentGoalService`,
  `TradingFeeService`).
