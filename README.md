# CryptoVault

**Beyond Traditional Crypto Management.**

CryptoVault is a desktop cryptocurrency portfolio management and trading
**simulation** platform. It lets a user monitor live market data, manage
multiple virtual wallets, simulate BUY / SELL / SWAP operations with
simulated fees, track transactions, analyse portfolio performance, set
investment goals and administer the platform.

> **CryptoVault is not a cryptocurrency exchange.** There are no real
> deposits, withdrawals, blockchain transactions or custody of real assets.
> All balances are virtual amounts stored in a local MariaDB database, and
> all trading is simulated. Market prices are read from the CoinGecko public
> API; trading fees are simulated platform fees, not real exchange fees.

---

## Table of contents

1. [Features](#features)
2. [Technology stack](#technology-stack)
3. [Architecture](#architecture)
4. [Project structure](#project-structure)
5. [Prerequisites](#prerequisites)
6. [Database setup](#database-setup)
7. [Configuration](#configuration)
8. [Building and running](#building-and-running)
9. [Running the tests](#running-the-tests)
10. [CoinGecko integration and offline behaviour](#coingecko-integration-and-offline-behaviour)
11. [Security](#security)
12. [Trading simulation and fees](#trading-simulation-and-fees)
13. [Limitations](#limitations)
14. [Troubleshooting](#troubleshooting)

---

## Features

### For USER accounts

- **Home** — market overview: global market cap, 24h volume, BTC dominance,
  24h market change, top gainers/losers and a top-10 ranking preview, plus a
  portfolio summary card.
- **Cryptocurrencies** — searchable, sortable, paginated market explorer
  (rank, name, price, 1h/24h/7d change, volume, market cap, circulating
  supply) with per-coin detail view (price history chart, description,
  supply, all-time high, official links, watchlist and Trade actions).
- **Portfolio** — total value, invested amount, unrealised P/L, holdings,
  performance chart and wallet distribution.
- **Watchlist** — track coins with live quotes; click a row to open the
  coin detail.
- **Wallets** — multiple named wallets, one default wallet, internal
  transfers between owned wallets, per-wallet transaction history.
- **Trading simulator** — BUY with USD, SELL crypto, SWAP between coins;
  quote → execute flow with validity window and price-drift protection.
- **Analytics** — realised/unrealised/total P/L, trading fees, return on
  invested cost basis, BTC benchmark, allocation by crypto/wallet/category,
  diversification and volatility risk metrics, portfolio snapshots,
  investment goals, and a read-only **Stress Test** (-10% / -30% / -50%
  scenarios on crypto holdings; only USD counts as cash — stablecoins such
  as USDT are treated as crypto and are shocked).
- **Transactions** — full history with type, pair, amounts, fees and
  references.
- **Notifications** — activity centre with categories, read/unread state,
  search, filters and pagination; unread badge in the header.
- **Profile / Settings** — profile editing, password change, preferences.

### For ADMIN accounts

Separate administration section (same authorisation rules enforced in the
service layer, not just hidden in the UI):

- Admin dashboard with platform statistics.
- User management: list, activate, suspend.
- Cryptocurrency catalogue management.
- Transaction monitor: platform-wide ledger with type/user/date filters
  and pagination.
- Audit logs viewer.

---

## Technology stack

| Layer        | Technology                                   |
|--------------|----------------------------------------------|
| Language     | Java 21                                      |
| UI           | JavaFX 21, FXML, CSS                         |
| Build        | Maven (maven-jar-plugin, javafx-maven-plugin)|
| Database     | MariaDB / MySQL via JDBC (HikariCP-free pool in `DatabaseManager`) |
| JSON         | Gson                                         |
| Passwords    | BCrypt (`spring-security-crypto`-style hasher, see `security/`) |
| Market data  | CoinGecko public REST API (`api.coingecko.com/api/v3`) |
| Charts       | JavaFX Charts                                |
| Tests        | JUnit 5                                      |

Architecture: **Controllers → Services → DAOs**. Controllers handle only
presentation; services own validation, authorisation and transactional
business logic; DAOs own all SQL via `PreparedStatement`. Financial values
use `java.math.BigDecimal` end to end.

---

## Architecture

```
JavaFX UI (FXML + controllers)
        │
        ▼
Services (business rules, authz, transactions)
        │
        ▼
DAOs (JDBC / PreparedStatement)
        │
        ▼
MariaDB  (cryptovault_db)

Side channels:
  CoinGeckoClient ──► CoinGecko REST API  (read-only market data)
  SessionManager   ──► in-memory authenticated session
  NavigationService──► role-checked view switching
```

Key design points:

- `NavigationService` centralises page loading **and** role-based
  authorisation; admin pages call `Authorization.requireAdmin()` in the
  service layer as well, so bypassing the UI cannot reach admin operations.
- Trading execution is atomic: balances are updated, the transaction row
  and wallet-asset rows are written inside one DB transaction; a failure
  rolls everything back.
- Market data is cached in memory and persisted to `price_history`; when
  the API is unreachable the UI shows cached/stale data clearly labelled.

---

## Project structure

```
CryptoVault/
├── pom.xml                     # Maven build, JavaFX plugin, surefire test DB
├── README.md
├── database/
│   ├── cryptovault_db.sql      # full schema + seed data (11 tables)
│   └── migrations/
│       ├── 007_usd_cash_asset.sql      # USD cash pseudo-asset
│       └── 008_portfolio_analytics.sql # portfolio_snapshots, investment_goals
├── src/main/java/com/cryptovault/
│   ├── MainApp.java            # entry point, --check-db, dev hooks
│   ├── config/AppConfig.java   # externalised settings (db, trading, CoinGecko)
│   ├── controller/             # FXML controllers (UI only)
│   ├── service/ + service/impl/# business logic
│   ├── dao/ + dao/impl/        # JDBC DAOs
│   ├── model/                  # domain models / records
│   ├── database/DatabaseManager.java
│   ├── security/               # BCrypt hasher, SessionManager, Authorization
│   ├── api/CoinGeckoClientImpl.java
│   ├── navigation/             # NavigationService, Navigable
│   ├── components/             # reusable JavaFX components
│   └── utils/                  # AdminBootstrap, DevMode, labels
├── src/main/resources/
│   ├── fxml/pages/             # all screens (incl. admin/*)
│   ├── css/theme.css, auth.css # Obsidian & Gold theme
│   ├── fonts/                  # bundled Cormorant Garamond + Manrope (OFL)
│   └── db.properties.example
└── src/test/java/com/cryptovault/  # JUnit 5 tests (test DB only)
```

---

## Prerequisites

| Tool     | Version | Notes                                             |
|----------|---------|---------------------------------------------------|
| JDK      | 21      | Temurin / Microsoft OpenJDK / any OpenJDK 21      |
| Maven    | 3.9.x   | Apache Maven                                      |
| MariaDB  | 10.4+   | via XAMPP is fine (`C:\xampp\mysql`), port 3306   |

Verify:

```powershell
java -version    # must report 21
mvn -version     # Apache Maven 3.9.x
```

---

## Database setup

1. Start **MySQL** in the XAMPP Control Panel (default port 3306).
2. Create/import the schema (creates all tables and seeds the
   cryptocurrency catalogue and an inert `admin` account whose password
   hash is intentionally invalid — it cannot log in):

   ```powershell
   C:\xampp\mysql\bin\mysql.exe -u root < database\cryptovault_db.sql
   ```

   or via phpMyAdmin → Import → `database/cryptovault_db.sql`.

3. Apply migrations in order if you are updating an existing database:

   ```powershell
   C:\xampp\mysql\bin\mysql.exe -u root cryptovault_db < database\migrations\007_usd_cash_asset.sql
   C:\xampp\mysql\bin\mysql.exe -u root cryptovault_db < database\migrations\008_portfolio_analytics.sql
   ```

   (`cryptovault_db.sql` already contains the final schema, so a fresh
   import does not need the migration files.)

Tables: `users`, `wallets`, `cryptocurrencies`, `wallet_assets`,
`transactions`, `watchlist`, `price_history`, `notifications`,
`audit_logs`, `portfolio_snapshots`, `investment_goals`.

### Creating an administrator

No default password is shipped. Create or reset an admin with the
bootstrap utility — the password is prompted interactively and is never
accepted as a command-line argument:

```powershell
mvn -q compile exec:java `
    -Dexec.mainClass="com.cryptovault.utils.AdminBootstrap" `
    -Dexec.args="admin admin@example.com"
```

The account is created/updated with role `ADMIN`, status `ACTIVE`, and a
fresh BCrypt hash.

### Demo reset

To wipe the development database and rebuild a clean, credible demo state
(1 admin + 1 demo user + 4 extra users, 11 listed cryptos, ~250
transactions, 91 portfolio snapshots, BTC/ETH/SOL price history, ~50
audit entries, 5 notifications):

```powershell
mvn -q compile exec:java `
    -Dexec.mainClass="com.cryptovault.utils.DemoResetSeeder" `
    "-Dexec.args=--clean-demo"
```

**This is destructive** — it deletes every row in every table before
reseeding. It requires the explicit `--clean-demo` argument and refuses
to run against the `cryptovault_test` schema. Demo credentials after a
reset: `admin@cryptovault.local` / `AdminPass123!` and
`demo@cryptovault.local` / `DemoPass123!`.

---

## Configuration

Database credentials are never hard-coded. `AppConfig` resolves settings
from (first match wins):

1. `-Dcryptovault.db.<key>` system properties,
2. `./config/db.properties`, `./db.properties`, or
   `~/.cryptovault/db.properties`,
3. classpath `/db.properties` (development only — **excluded from the
   packaged JAR**),
4. built-in defaults matching a stock XAMPP install
   (`localhost:3306`, `cryptovault_db`, `root`, empty password).

Copy `src/main/resources/db.properties.example` to one of the external
locations and edit:

```properties
db.host=localhost
db.port=3306
db.name=cryptovault_db
db.user=root
db.password=
db.pool.max=10
```

`db.properties` is git-ignored — never commit real credentials.

Optional overrides (system properties):

| Property                              | Default | Meaning                              |
|---------------------------------------|---------|--------------------------------------|
| `cryptovault.trade.fee.rate`          | `0.001` | Simulated fee rate (0.1%)            |
| `cryptovault.trade.quote.ttl`         | `60`    | Quote validity in seconds            |
| `cryptovault.trade.price.tolerance`   | `0.005` | Max price drift quote→execute (0.5%) |

---

## Building and running

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-21"
mvn clean compile     # compile
mvn javafx:run        # launch the application
mvn clean package     # build target/CryptoVault-*.jar (thin JAR)
```

The packaged JAR is a **thin JAR** — it does not bundle dependencies.
Run it through Maven (`mvn javafx:run`) or with the full dependency
classpath; see *Limitations*.

Headless connectivity check (no UI):

```powershell
mvn -q exec:java -Dexec.mainClass="com.cryptovault.MainApp" -Dexec.args="--check-db"
# expected: DB CONNECTED: MariaDB <version> — status OK
```

### Development hooks (inert unless `-Dcryptovault.dev=true`)

| Property                        | Effect                                   |
|---------------------------------|------------------------------------------|
| `cryptovault.screen`            | `login` / `register` / `main`            |
| `cryptovault.devlogin`          | `email:password` auto-login              |
| `cryptovault.page`              | open a page directly (e.g. `home`)       |
| `cryptovault.coin`              | open a coin detail on the market page    |
| `cryptovault.size`              | window size, e.g. `1280x720`             |
| `cryptovault.snapshot`          | write a scene screenshot to a PNG path   |
| `cryptovault.snapshot.delay`    | ms to wait before the snapshot           |

These hooks are disabled in normal runs; never enable `cryptovault.dev`
in a shared/production environment.

---

## Running the tests

Tests run against a **dedicated schema `cryptovault_test`** — never the
development database. Surefire injects
`-Dcryptovault.db.name=cryptovault_test`, and `TestDatabase.ensureReady()`
creates/migrates that schema automatically.

```powershell
mvn clean test
```

Latest verified result: **288 tests — 0 failures, 0 errors, 0 skipped.**

Coverage includes authentication/lockout, wallet operations and transfers,
trading (BUY/SELL/SWAP, fees, quote expiry, rollback), market query/sort
logic, analytics calculations, stress test, notifications, admin
authorisation and DAO-level integration tests.

---

## CoinGecko integration and offline behaviour

- Base URL: `https://api.coingecko.com/api/v3` (configurable via
  `AppConfig.coingeckoBaseUrl()`).
- Used for: market overview + global stats, coin search/list with
  1h/24h/7d changes and supply, coin detail + description, historical
  price series for charts, and batch prices for portfolio valuation.
- Responses are cached in memory; historical prices persist in
  `price_history`.
- **Offline / API-down behaviour:** the app still opens and all local
  portfolio data remains fully usable. Market sections show cached or
  stale data with an explicit "cached/stale" badge; when nothing is
  available they show "unavailable"/`N/A` — never fabricated prices.
- Trading refuses to execute on missing or untrusted quotes (quote TTL +
  price-drift tolerance); USD cash is priced internally at a fixed $1.00.

---

## Security

- Passwords hashed with **BCrypt**; never stored or logged in plaintext.
- Login lockout after repeated failures (see `AuthServiceImpl`,
  `MAX_FAILED_ATTEMPTS = 5`).
- Session-based authentication (`SessionManager`); every service entry
  point calls `Authorization.requireAuthenticated()` /
  `requireAdmin()` — authorisation is enforced server-side (service
  layer), independent of UI visibility.
- All SQL via `PreparedStatement` (no string-concatenated queries).
- `BigDecimal` for every monetary value; `HALF_UP` rounding, fixed scales.
- Admin bootstrap requires an interactive password prompt — credentials
  cannot leak through shell history or process lists.
- Audit log (`audit_logs`) records administrative and security-relevant
  actions.
- Dev hooks are inert unless `-Dcryptovault.dev=true`.

---

## Trading simulation and fees

- **BUY** spends USD (or sells crypto for USD via **SELL**); **SWAP**
  exchanges one crypto for another through USD legs.
- Flow: request a **quote** → review price/fee → **execute** within the
  quote TTL (default 60 s). Execution re-validates balances and rejects
  stale quotes or price drift beyond tolerance (default 0.5%).
- Simulated fee: `trade.fee.rate` (default **0.1%**) applied per trade,
  recorded on the transaction row.
- Every executed trade writes `transactions` rows atomically with the
  balance updates; failures roll back completely.
- These are **simulated** fees for a demo engine — not real exchange fees.

---

## Limitations

- **Simulation only** — no real money, deposits, withdrawals, custody or
  blockchain interaction.
- Desktop app connects **directly** to the database; it is not a
  client-server architecture and must not be exposed to untrusted
  networks.
- The packaged JAR is thin — dependencies are not bundled; run via
  `mvn javafx:run` or assemble a full classpath/jlink image for
  distribution.
- Market data depends on CoinGecko availability and its rate limits;
  offline use relies on cached/history data.
- Settings page preferences are stored locally; some preference categories
  are informational only.
- Single-user-per-session desktop model — no multi-window concurrent
  sessions of the same account.

---

## Troubleshooting

| Symptom | Check |
|---|---|
| `DB CONNECTED` fails / app won't start | XAMPP MySQL running on 3306; `db.properties` credentials; run `--check-db` |
| Login fails for `admin` | Expected — seed hash is invalid; run `AdminBootstrap` |
| Market shows "unavailable"/stale | No internet or CoinGecko rate-limited; cached data still shown with badge |
| Trade quote rejected | Quote expired (>60 s) or price moved >0.5% — request a new quote |
| Tests fail to connect | `cryptovault_test` schema is auto-created; ensure MariaDB is running |
| Port 3306 in use | Another MySQL/MariaDB instance; stop it or change `db.port` |
