# CryptoVault — Explication complète du projet

> Document de référence technique pour la soutenance EMSI.
> Chaque affirmation est fondée sur le code source réel du projet
> (`C:\Users\ILIOU\Desktop\CryptoVault`). Les exemples numériques sont
> **purement illustratifs** et ne représentent aucune transaction réelle.

---

## Table des matières

1. [Le projet et sa raison d'être](#1-le-projet-et-sa-raison-dêtre)
2. [Architecture générale](#2-architecture-générale)
3. [Fonctionnalités détaillées](#3-fonctionnalités-détaillées)
4. [Base de données](#4-base-de-données)
5. [Intégration CoinGecko](#5-intégration-coingecko)
6. [Sécurité](#6-sécurité)
7. [Interface utilisateur et design](#7-interface-utilisateur-et-design)
8. [Configuration et exécution](#8-configuration-et-exécution)
9. [Tests et assurance qualité](#9-tests-et-assurance-qualité)
10. [Inventaire technique des classes](#10-inventaire-technique-des-classes)
11. [Scénarios d'exécution de bout en bout](#11-scénarios-dexécution-de-bout-en-bout)
12. [Préparation à la soutenance](#12-préparation-à-la-soutenance)
13. [Glossaire et abréviations](#13-glossaire-et-abréviations)

---

## 1. Le projet et sa raison d'être

### 1.1 Qu'est-ce que CryptoVault ?

CryptoVault est une **application desktop** de gestion de portefeuille de
cryptomonnaies et de **simulation** de trading. Elle permet à un utilisateur
de suivre des cours de marché réels (CoinGecko), de gérer plusieurs
portefeuilles virtuels, de simuler des ordres BUY / SELL / SWAP avec des
frais, de consulter des analytics financières, de se fixer des objectifs
d'investissement, et — pour les administrateurs — de gérer les comptes et
consulter les journaux.

**CryptoVault n'est pas une exchange.** Aucun argent réel ne circule : les
soldes sont des montants virtuels en base MariaDB, les ordres sont simulés,
aucune transaction blockchain n'est effectuée et aucun actif n'est détenu.

### 1.2 Problème résolu

Le suivi d'un portefeuille crypto multi-actifs exige des cours temps réel,
une valorisation cohérente, un historique d'opérations et des indicateurs
(P/L, allocation, risque). Les outils existants sont soit de vraies
exchanges (contraintes réglementaires, risque financier), soit de simples
calculateurs sans moteur d'ordres. CryptoVault propose un **environnement
pédagogique complet et sans risque** : toutes les mécaniques d'une
plateforme de trading (devis, frais, exécution atomique, coût de base,
P/L réalisé) sont implémentées et vérifiables sur des données réelles de
marché.

### 1.3 Utilisateurs et périmètre

- **USER** : particuliers qui simulent leur activité d'investissement.
- **ADMIN** : gestion des comptes (activation/suspension), catalogue
  crypto, monitoring des transactions, journal d'audit.

### 1.4 Réel vs simulé — distinction fondamentale

| Donnée | Source | Réalité |
|---|---|---|
| Prix, capitalisation, volume, dominance, descriptions | API CoinGecko | **Réelle** (donnée externe publique) |
| Comptes, portefeuilles, soldes, transactions, watchlist, notifications | MariaDB locale | **Réelle** (persistance propre à l'app) |
| Opérations BUY/SELL/SWAP, soldes résultants, frais | Moteur interne | **Simulée** — aucune exchange, aucun blockchain |
| USD « cash » | pseudo-actif en base | **Virtuel** — pas de dépôt/retrait réel |

### 1.5 Choix technologiques et justifications

| Choix | Justification |
|---|---|
| **Java 21** | LTS, `BigDecimal` natif indispensable pour la finance, `java.net.http` pour l'API |
| **JavaFX 21 + FXML** | UI desktop riche (tables, charts, composants custom) sans framework web |
| **MariaDB** | SGBD relationnel ACID local (XAMPP), idéals pour un projet académique |
| **Maven** | Build reproductible, gestion des dépendances, plugins JavaFX/surefire |
| **CoinGecko** | API publique **sans clé**, endpoints markets/global/chart complets |
| **Gson** | Parsing JSON simple et suffisant pour l'API CoinGecko |
| **BCrypt** (`at.favre.lib`) | Hachage de mots de passe avec sel aléatoire, lent par conception |
| **JUnit 5** | Tests unitaires + intégration sur base dédiée |

### 1.6 Ce qui différencie CryptoVault d'un simple viewer de prix

Un viewer affiche des cours. CryptoVault ajoute : des **portefeuilles
virtuels** avec coût de base, un **moteur d'ordres complet** (devis →
exécution atomique → frais → P/L), des **analytics** (benchmark BTC,
risque, snapshots), des **notifications**, une **couche admin** et une
**persistance** relationnelle réelle.

---

## 2. Architecture générale

### 2.1 Vue d'ensemble

```
┌─────────────────────────────────────────────────────────────┐
│                     JavaFX / FXML UI                        │
│  login.fxml, main.fxml, pages/*.fxml, css/theme.css         │
│  Controllers : Login, Register, Main, Home, Market,         │
│  Watchlist, Wallets, Trading, Analytics, Transactions,      │
│  Notifications, Profile, Settings, Admin*                   │
└──────────────────────────┬──────────────────────────────────┘
                           │ appels directs (pas de framework)
                           ▼
┌─────────────────────────────────────────────────────────────┐
│                    Services (métier)                        │
│  Auth, Wallet, WalletTransfer, Trading, Portfolio,          │
│  PortfolioAnalytics, Market, Watchlist, TransactionHistory, │
│  Notification, InvestmentGoal, Admin, TradingFee            │
│  + calculateurs purs : PortfolioCalculator,                 │
│    PortfolioAnalyticsCalculator, MarketQuery                │
└───────┬──────────────────────────────┬──────────────────────┘
        │ JDBC / PreparedStatement     │ HTTP (java.net.http)
        ▼                              ▼
┌───────────────────┐        ┌──────────────────────┐
│     MariaDB       │        │  CoinGecko API v3    │
│ 11 tables, InnoDB │        │  (données publiques) │
└───────────────────┘        └──────────────────────┘
```

### 2.2 Responsabilités des couches

- **Controllers** (`controller/`) : chargent les événements UI
  (`@FXML onAction`), appellent les services, mettent à jour les labels/
  tables via `Platform.runLater`, lancent les appels longs dans des
  `Task` JavaFX (jamais sur le thread UI). **Aucun SQL, aucune règle
  métier.**
- **Services** (`service/` + `service/impl/`) : validation des entrées,
  autorisation (`Authorization.requireAuthenticated/requireAdmin`),
  calculs financiers `BigDecimal`, coordination des transactions JDBC
  (commit/rollback), appels à l'API externe.
- **DAOs** (`dao/` + `dao/impl/`) : tout le SQL via `PreparedStatement`,
  mapping `ResultSet` → modèles, verrous `FOR UPDATE`.
- **Modèles** (`model/`) : POJOs immuables ou quasi (records pour les
  DTOs comme `MarketOverview`, `StressTestResult`, `TradingFee`).
- **Calculateurs purs** (`PortfolioCalculator`,
  `PortfolioAnalyticsCalculator`, `MarketQuery`) : fonctions statiques
  sans I/O — c'est ce qui rend 281 tests possibles sans UI ni réseau.

### 2.3 Pourquoi cette séparation ?

- **Testabilité** : les calculateurs purs se testent sans base ni API ;
  les services s'intègrent sur `cryptovault_test` ; les contrôleurs sont
  minces.
- **Sécurité** : l'autorisation est vérifiée dans les services — contourner
  l'UI (ou un futur client) ne donne aucun accès.
- **Maintenabilité** : changer la source de prix (CoinGecko → autre)
  n'impacte que `MarketServiceImpl`/`CoinGeckoClientImpl`.

### 2.4 Navigation et session

`NavigationService` (package `navigation/`) est le **routeur central** :

- `enum Page` : chaque page = fichier FXML + titre + rôle requis.
- `navigate(Page)` : vérifie le rôle (`requireAdmin` pour les pages
  ADMIN), charge le FXML via `FXMLLoader`, injecte le service via
  l'interface `Navigable.setNavigation`, remplace le contenu du
  `StackPane` hôte.
- Liens profonds à usage unique : `pendingCoinSymbol` /
  `pendingTradeSymbol`, consommés par `consumePendingCoin()` /
  `consumePendingTrade()` à la première page cible — utilisés par la
  watchlist, le home et le bouton Trade du détail coin.

`SessionManager` garde l'utilisateur connecté en mémoire (champ
`volatile`, méthodes `synchronized`) ; `logout()` efface. La session est
**volatile** : elle ne survit pas au redémarrage de l'application —
choix assumé pour une app desktop académique.

```mermaid
flowchart LR
    A[MainApp.start] --> B{dev hooks?}
    B -->|devlogin| C[AuthService.login]
    B -->|sinon| D[login.fxml]
    C --> E[main.fxml + MainController]
    D -->|login OK| E
    E --> F[NavigationService.navigate Page]
    F --> G{role OK?}
    G -->|USER| H[pages user/*]
    G -->|ADMIN| I[pages admin/*]
```

---

## 3. Fonctionnalités détaillées

### 3.1 Authentification et gestion de compte

**Fichiers** : `controller/LoginController.java`,
`controller/RegisterController.java`, `service/AuthService.java`,
`service/impl/AuthServiceImpl.java`, `security/PasswordHasher.java`,
`security/SessionManager.java`, `security/Authorization.java`,
`utils/AdminBootstrap.java`, `validation/PasswordValidator.java`,
`validation/EmailValidator.java`, tables `users`, `audit_logs`.

#### Inscription (`AuthServiceImpl.register`)

1. Validation : `EmailValidator` (format), `PasswordValidator` (longueur/
   complexité), confirmation identique, email unique (`uq_users_email`).
2. Hachage BCrypt coût 12 (`PasswordHasher.hash` → `at.favre.lib.crypto.bcrypt`).
3. Transaction JDBC unique : `INSERT users` (rôle forcé `USER` — le client
   ne peut jamais s'auto-promouvoir ADMIN), `INSERT wallets` (portefeuille
   par défaut), `creditStartingFunds` (dépôt virtuel de **10 000 USD**),
   `auditDAO.log("USER_REGISTER")` — **tout commit ou rollback ensemble**.
4. Retour `user.withoutCredentials()` (le hash ne sort jamais du service).

#### Connexion (`AuthServiceImpl.login`) — flux exact

```
login(email, password)
 ├─ normalise l'email (trim + lowercase)
 ├─ userDAO.findByEmail
 │    └─ absent → PasswordHasher.verify(DUMMY_HASH, …)  // égalise le timing
 │         throw InvalidCredentialsException             // anti-énumération
 ├─ lockedUntil > now → AuthException("temporarily locked")
 ├─ PasswordHasher.verify(hash, password) == false
 │    ├─ userDAO.incrementFailedAttempts(id)
 │    ├─ si échecs+1 >= 5 → userDAO.lockAccount(id, now+15min)
 │    ├─ audit LOGIN_FAILED
 │    └─ throw InvalidCredentialsException
 ├─ status == SUSPENDED → resetFailedAttempts + audit LOGIN_SUSPENDED
 │    throw AccountSuspendedException
 ├─ status != ACTIVE → AuthException
 ├─ resetFailedAttempts + updateLastLogin + audit LOGIN_SUCCESS
 └─ SessionManager.login(user) → utilisateur en session
```

- **Verrouillage** : 5 échecs → `locked_until = now + 15 min`
  (`MAX_FAILED_ATTEMPTS=5`, `LOCK_MINUTES=15`). Le contrôle se fait
  **avant** la vérification du mot de passe (pas d'oracle). À l'expiration,
  `locked_until` est dans le passé → login normal ; la connexion réussie
  remet `failed_login_attempts=0` et `locked_until=NULL`.
- **Anti-énumération** : pour un email inconnu, on vérifie quand même un
  hash factice (`DUMMY_HASH`) pour égaliser le temps de réponse.
- **Logout** : `audit LOGOUT` puis `SessionManager.logout()`.
- **Sessions** : `validateSession()` revérifie le statut à chaque appel —
  un compte suspendu voit sa session purgée à la volée
  (`validateSessionDropsSuspendedUser` le prouve).
- **AdminBootstrap** (`utils/`) : utilitaire CLI qui **prompt** le mot de
  passe en interactif (jamais en argument — testé par
  `commandLinePasswordArgumentsAreRejected`), hache en BCrypt, upsert le
  compte ADMIN. Le seed SQL contient un hash `CHANGE_ME_BCRYPT_HASH`
  invalide : le compte `admin` seed **ne peut pas se connecter** tant
  qu'AdminBootstrap n'a pas été exécuté.

**Tests** : `AuthServiceImplTest` (22 tests), `PasswordHasherTest`,
`EmailValidatorTest`, `PasswordValidatorTest`, `AdminBootstrapTest` (6),
`TestDatabaseGuardTest`.

---

### 3.2 Home — vue d'ensemble marché

**Fichiers** : `fxml/pages/home.fxml`, `controller/HomeController.java`.

Page d'accueil USER (première page après login — `MainController` navigue
vers `Page.HOME`). Contenu :

- **4 `StatCard`** alimentées par `MarketService.getMarketOverview()` →
  `MarketOverview(GlobalStats, List<CoinMarketData>, stale, fetchedAt)` :
  capitalisation totale, volume 24h, dominance BTC, variation 24h du marché
  (avec sous-texte « Bullish/Bearish »).
- **Top 3 gagnants / perdants** : calculés côté client par tri sur
  `change24hPct` (`renderMovers`) — aucune métrique inventée, seulement les
  champs CoinGecko.
- **Table top 10** par rang (`renderTop`), lignes cliquables →
  `navigation.navigateToCoin(symbol)`.
- **Carte portefeuille** : `PortfolioService.getSummary()` →
  `PortfolioSummary` (valeur, investi, P/L latent + %, compteurs
  assets/wallets).
- **Badge « cached »** si `overview.stale()` ou `marketService.isStale()` ;
  label « Market data unavailable » si l'appel échoue — le reste de la
  page (portefeuille) continue de s'afficher.

**Point clé** : le chargement se fait dans un `Task` JavaFX ; les deux
sources (marché + portefeuille) sont isolées par `try/catch` — une panne
CoinGecko ne casse pas la page.

---

### 3.3 Explorateur de marché (Cryptocurrencies)

**Fichiers** : `fxml/pages/market.fxml`, `controller/MarketController.java`
(≈750 lignes), `service/MarketQuery.java`, `service/MarketServiceImpl.java`,
`api/CoinGeckoClientImpl.java`.

#### Données par ligne (`CoinMarketData`)

`geckoId`, `symbol`, `name`, `logoUrl`, `marketCapRank`, `priceUsd`,
`change1hPct`, `change24hPct`, `change7dPct`, `volume24hUsd`,
`marketCapUsd`, `circulatingSupply` — les trois derniers champs nullables
→ affichés `—`/`N/A` si l'API ne les fournit pas. **L'USD n'apparaît
jamais** : `CoinGeckoClientImpl` filtre les `gecko_id NULL` et les listings
marché n'incluent que les cryptos réelles.

#### Colonnes et tri

Colonnes : `#`, Actif (logo+nom), Prix, **1h**, **24h**, **7d**, Volume,
Market cap, Offre en circulation, Watchlist, Trade (détail). Le tri est
**délégué au serveur de tri local** `MarketQuery` (classe pure) avec
`SortKey { MARKET_CAP, PRICE, CHANGE_1H, CHANGE_24H, CHANGE_7D, VOLUME_24H,
NAME, RANK }` — `nullsLast` partout pour les valeurs absentes.

#### Recherche / filtres / pagination

`MarketQuery` expose `filter` (ALL / GAINERS / LOSERS / STABLECOINS),
`search` (insensible à la casse sur symbole **et** nom), `sort`,
`page`/`pageSize` — testé par `MarketQueryTest` (18 tests, cas limites
null/vide inclus).

#### Détail coin

Clic sur une ligne → `openDetail` : `MarketService.getCoinDetail(symbol)`
(résout par symbole ou gecko_id, cache 5 min `DETAIL_TTL_MS`) →
`CoinDetail` (description HTML, `websiteUrl`, supplies, ATH,
`athChangePct`, `genesisDate`, variations 1h/24h/7d héritées de
`CoinMarketData`). Le contrôleur affiche : en-tête, 6 `StatCard`-like
(prix, market cap, volume, **1h change**, **7d change**, offre), graphique
d'historique (`coinPriceSeries` → vraies données `price_history`/API),
description assaincie, lien officiel, boutons **Watchlist** et **Trade**.

#### Comportement hors-ligne

- API OK → données live.
- API KO + cache mémoire → données marquées **stale** (badge).
- API KO + pas de cache → `price_history` (dernières valeurs persistées).
- Rien → `MarketDataException` → état d'erreur explicite, **jamais de
  valeurs fabriquées**.

---

### 3.4 Watchlist

**Fichiers** : `fxml/pages/watchlist.fxml`, `controller/WatchlistController.java`,
`service/WatchlistServiceImpl.java`, `dao/WatchlistDAO`.

- `watchlist` table : `UNIQUE(user_id, crypto_id)` → **anti-doublon au
  niveau SQL** ; `add` retourne `false` si déjà présent (test
  `duplicateAddReturnsFalse`).
- `watchlistQuotes()` joint la watchlist aux prix live
  (`MarketService.getPrices`) — la page affiche prix, variation 24h,
  market cap.
- **Propriété** : toutes les requêtes filtrent `user_id` de la session ;
  `watchlistIsolatedPerUser` le vérifie.
- Clic sur une ligne → `navigation.navigateToCoin(symbol)` (sauf clic sur
  le bouton Remove — `clickedInteractive` filtre les événements).
- Alertes prix : colonnes `alert_price_up/down` existent en base mais
  **aucune fonctionnalité d'alerte n'est implémentée** — le service ne les
  exploite pas (limitation honnête).

---

### 3.5 Portefeuilles et transferts internes

**Fichiers** : `fxml/pages/wallets.fxml`,
`controller/WalletsController.java`, `service/WalletServiceImpl.java`,
`service/WalletTransferServiceImpl.java`, `dao/WalletDAO`,
`dao/WalletAssetDAO`.

#### Règles (`WalletServiceImpl`)

- Un portefeuille **par défaut** par utilisateur (créé à l'inscription).
- Nom unique par utilisateur (`uq_wallets_user_name`), validation des noms.
- Suppression : **interdite** si c'est le seul portefeuille
  (`cannotDeleteOnlyWallet`) ou s'il contient des assets
  (`cannotDeleteWalletWithAssets`) ; la suppression du défaut **promeut**
  un autre portefeuille (`deleteDefaultWalletPromotesNewDefault`).
- `setDefault` est exclusif (les autres repassent `is_default=0`).
- Chaque wallet a un `wallet_type` ∈ {SPOT, STAKING, SAVINGS} et un statut
  ACTIVE/ARCHIVED.

#### Transfert interne (`WalletTransferServiceImpl.transfer`)

Séquence réelle (une seule transaction JDBC) :

```
transfer(fromWalletId, toWalletId, cryptoSymbol, amount)
 ├─ validations : wallets différents, montant > 0, crypto connue,
 │    les deux wallets appartiennent à l'utilisateur courant
 ├─ conn.setAutoCommit(false)
 ├─ walletDAO.findByIdForUpdate(…) sur les DEUX wallets
 │    dans l'ordre d'id croissant  → anti-deadlock
 ├─ assetDAO.findAssetForUpdate(source, crypto) → solde verrouillé
 │    └─ insuffisant → InsufficientFundsException → rollback
 ├─ mise à jour source (quantity −= amount, total_invested proportionnel)
 ├─ upsert destination (quantity += amount, cost basis reporté)
 ├─ txDAO.insert : 2 lignes SEND + RECEIVE (même transfer/group)
 ├─ audit log
 ├─ commit  → notification post-commit (best-effort)
 └─ catch → rollback intégral
```

La concurrence est gérée par les verrous `FOR UPDATE` + ordre d'id : les
tests `concurrentTransfersCannotOverdraw` et
`sequentialOverspendCannotOverdraw` le prouvent. Les transfents sont des
lignes `transactions` de type `SEND`/`RECEIVE` avec `is_demo=1` —
**jamais assimilables à des virements blockchain**.

---

### 3.6 Moteur de trading simulé — section la plus importante

**Fichiers** : `fxml/pages/trading.fxml`,
`controller/TradingController.java`, `service/TradingService.java`,
`service/impl/TradingServiceImpl.java` (826 lignes),
`service/TradingFeeService.java`, `service/impl/TradingFeeServiceImpl.java`,
`model/TradeOrder.java`, `model/TradeQuote.java`, `model/TradeResult.java`.

#### Modèle mental : deux temps stricts

```
createQuote(order)  →  TradeQuote (figée, TTL 60 s, snapshot prix)
        │                stockée en mémoire (ConcurrentHashMap, états)
        ▼
executeQuote(quoteId) → TradeResult (transaction DB atomique)
```

Une quote **ne peut pas être rejouée** : machine à états
`QuoteEntry { NEW, PROCESSING, EXECUTED, FAILED, EXPIRED }` synchronisée
sur l'entrée — un seul thread passe `NEW→PROCESSING`, les autres sont
rejetés (`quoteCannotExecuteTwice`,
`concurrentExecuteSameQuoteHasSingleWinner`).

#### Frais (`TradingFeeServiceImpl`)

```java
fee = notionalUsd × rate,  scale 8, HALF_UP
```

- `rate` par défaut **0,001 = 0,1 %** (`AppConfig.tradeFeeRate()` ←
  `trade.fee.rate` ou `-Dcryptovault.trade.fee.rate`).
- Constructeur : `rate < 0` ou `null` → `IllegalArgumentException`.
- Notionnel nul/négatif → frais `0.00000000` (scale `FEE_SCALE=8`).
- **Testé** : `TradingFeeServiceImplTest` (7 tests) +
  `service/impl/TradingFeeServiceImplTest` existant.

#### BUY — deux modes (`quoteBuy`)

| Mode | `amount` signifie | Frais | Débit USD (`usdDebit`) |
|---|---|---|---|
| `USD` | montant en dollars | `fee(usdIn)` puis `qty = (usdIn − fee)/price` | `usdIn` (le frais est **dedans**) |
| `CRYPTO` | quantité de crypto | `fee(qty×price)` puis `usdDebit = gross + fee` | `gross + fee` |

Exécution `execBuy` (sous verrou wallet + verrou asset) :

1. `findByIdForUpdate(wallet)` → vérifie `userId` et statut ACTIVE.
2. `findAssetForUpdate(USD)` → solde cash ; insuffisant →
   `InsufficientFundsException` → rollback.
3. USD `quantity -= usdDebit`, `total_invested = quantity` (prix unitaire
   $1 par construction).
4. Crypto `quantity += destQty`, `total_invested += usdDebit` —
   **le coût de base inclut les frais** (payés en USD dans les deux modes,
   jamais double-comptés).
5. `INSERT transactions` type `BUY` (UUID unique, `metadata_json` avec
   `trade_group`, `quote_id`, `usd_debit`).
6. `audit TRADE_BUY` dans la même transaction → `commit`.

#### SELL (`quoteSell` + `execSell`)

1. Quantité > 0, solde crypto suffisant (réservé à la quote, **revérifié
   sous verrou** à l'exécution).
2. `gross = qty × price` ; `fee = feeService.feeFor(gross)` ;
   `net = gross − fee` (plancher 0).
3. `costBasisOut = qty × avg_buy_price` (du **verrouillé** — la vérité,
   pas l'estimation de la quote).
4. `realizedPl = net − costBasisOut` — **P/L réalisé calculé à
   l'exécution**, stocké dans `metadata_json`.
5. `total_invested` réduit proportionnellement ; à quantité nulle →
   `total_invested = 0` (pas de résidu).
6. USD `quantity += net` ; `INSERT SELL` ; commit.

#### SWAP (`quoteSwap` + `execSwap`)

1. `srcValue = qty × fromPrice` ; `fee = fee(srcValue)` ;
   `netValue = srcValue − fee` ; `destQty = netValue / toPrice`
   (scale 8, HALF_UP) ; `destQty ≤ 0` → rejet.
2. Débit source : quantité −= qty, `total_invested -= qty × avgBuy`
   (proportionnel).
3. Crédit destination : `total_invested += netValue` (coût de base = valeur
   nette réellement échangée).
4. **Deux lignes `transactions`** : `SWAP_SELL` (jambe source,
   `counter_crypto_id` = destination, `realized_pl_usd` dans metadata) et
   `SWAP_BUY` (jambe destination) — même `trade_group` UUID.
5. Le P/L de swap n'est compté **qu'une fois** (jambe source) — testé par
   `swapRealizedPlCountedOnceNotPerLeg`.

#### Protection des quotes

- **TTL** : `QUOTE_TTL = 60 s` (`AppConfig.tradeQuoteTtlSeconds`) ; à
  l'exécution, `expiresAt` dépassé → `QuoteExpiredException`, état EXPIRED.
- **Dérive de prix** : `verifyPricesFresh` re-télécharge les prix live et
  compare au `priceSnapshot` figé à la quote ; dérive relative >
  `PRICE_TOLERANCE` (0,005 = 0,5 %) → `PriceChangedException` ; prix
  indisponible → rejet aussi.
- **Prix manquant à la quote** : `requirePrice` → exception → pas de quote.
- **Nettoyage** : `purgeExpiredQuotes` à chaque création.

#### Atomicité

`executeInTransaction` : `setAutoCommit(false)` → verrou wallet
(`FOR UPDATE`) → vérif propriétaire/statut → `execBuy/Sell/Swap` →
`audit` → `commit`. Toute exception → `rollback`. Le P/L réalisé, les soldes
et les lignes transactions sont **inséparables**. Après commit seulement :
`recordSnapshotQuietly()` + `notifyTradeQuietly()` — **une notification en
échec ne peut jamais invalider un trade commité** (test
`notificationFailureNeverFailsCommittedTrade`, `failedTradeProducesNoNotification`).

**Exemple illustratif** (chiffres fictifs) : BUY USD-mode 500 $ de BTC à
50 000 $, frais 0,1 % → `fee = 0.50`, `qty = 499.50/50000 = 0.00999000`,
`usdDebit = 500`. SELL de 0,005 BTC à 55 000 $ → `gross = 275`,
`fee = 0.275`, `net = 274.725`, coût de base proportionnel retiré,
`realizedPl = net − coûtBase`.

**Tests** : `TradingServiceImplTest` (24 tests) — modes, frais, soldes,
TTL, dérive, rollback, concurrence, propriété, prix manquant.

---

---

### 3.7 Portefeuille (Portfolio)

**Fichiers** : `fxml/pages/dashboard.fxml`,
`controller/DashboardController.java`, `service/PortfolioServiceImpl.java`,
`service/PortfolioCalculator.java`.

`PortfolioService.getSummary()` agrège `wallet_assets` de l'utilisateur :

- `totalValueUsd = Σ currentValue` — valorisation **unifiée** : prix live
  si disponible, **coût de base** sinon (`enrichWithPrices` : un holding
  sans prix est porté à `totalInvested`, P/L latent = 0, flag
  `priceAvailable=false` → l'UI affiche « at cost »).
- `totalInvestedUsd = Σ total_invested` sur **tous** les holdings.
- `unrealizedPlUsd = Σ (currentValue − totalInvested)` ;
  `unrealizedPlPct = pl / invested × 100` (0 si investi = 0).
- `cryptoCount`, `walletCount`, `marketDataAvailable`.

**USD** : traité comme un actif (`symbol="USD"`, prix fixe $1.00 par
`MarketServiceImpl`) — il compte dans la valeur et l'investi, et apparaît
dans les allocations comme catégorie « Cash ». Dans le **classement
meilleur/pires** de l'analytics, USD est explicitement exclu
(`bestWorstAssetExcludesUsdCash`, `bestWorstAssetNullWhenOnlyCashHeld`).

---

### 3.8 Analytics du portefeuille

**Fichiers** : `fxml/pages/analytics.fxml`,
`controller/AnalyticsController.java`,
`service/PortfolioAnalyticsService.java`,
`service/impl/PortfolioAnalyticsServiceImpl.java`,
`service/PortfolioAnalyticsCalculator.java` (≈350 lignes de formules pures).

#### Formules implémentées (`PortfolioAnalyticsCalculator`)

| Métrique | Formule | Notes |
|---|---|---|
| `totalPl` | `realized + unrealized` | scale 8, HALF_UP |
| `returnPct` | `totalPl ÷ baseCapital × 100` | **sur le coût de base investi** (ou capital de départ implicite `valeur − totalPl`), pas un ROI sur capital initial — `null` si base ≤ 0 |
| Allocation | parts de `quantity × prix` par dimension CRYPTO/WALLET/CATEGORY, triées desc | les non-pricés sont exclus du dénominateur et divulgués séparément (`unpricedValue` au coût) |
| `diversificationScore` | HHI normalisé : `(1 − Σwᵢ²) / (1 − 1/N) × 100` | 100 = poids égaux, →0 = mono-actif ; `null` si N < 2 |
| `concentrationPct` | `max(wᵢ) × 100` | plus gros poids |
| `periodReturnPct` | `(dernier − premier) ÷ premier × 100` | entre snapshots |
| `volatilityPct` | écart-type des rendements de période × 100 | sur historique de prix, `null` si < minPoints |
| Benchmark BTC | `alignBenchmark` : apparie chaque snapshot au point `price_history` BTC le plus proche, **rejette si > 24 h** d'écart | pas de benchmark si historique insuffisant |
| Réalisé | provient des `transactions` SELL/SWAP_SELL via `realized_pl_usd` (métadonnées) | flux de transactions réelles |

#### Snapshots (`recordSnapshot`, `ensureRecentSnapshot`)

- Instantané `portfolio_snapshots(user_id, total_value_usd, invested_usd,
  asset_count, recorded_at)` — valorisation live ou coût de base.
- `ensureRecentSnapshot()` (appelé au chargement de la page analytics) :
  n'écrit que si le dernier snapshot a **plus de 15 minutes**
  (`SNAPSHOT_THROTTLE_MINUTES`) — throttle anti-spam.
- `portfolioSeries(from,to)` et `snapshotHistory()` pour les charts.

#### Catégories

`categoryOf(symbol)` : `USD` → Cash ; stablecoins (USDT, USDC, DAI, BUSD,
TUSD, FDUSD…) → Stablecoin ; sinon Crypto.

#### Test de stress — voir §3.9.

**Tests** : `PortfolioAnalyticsCalculatorTest` (19), `PortfolioAnalyticsServiceImplTest` (22),
`PortfolioCalculatorTest`, `InvestmentGoalServiceImplTest`.

---

### 3.9 Test de stress (Stress Test)

**Fichiers** : `service/PortfolioAnalyticsCalculator.java::stressTest`,
`service/impl/PortfolioAnalyticsServiceImpl.java::stressTest` (L360–384),
`model/StressScenario.java`, `model/StressTestResult.java`,
`controller/AnalyticsController.java::renderStress` (L364–384),
section dédiée dans `analytics.fxml`.

#### Principe

Simulation **hypothétique et en lecture seule** : « et si tout mon crypto
perdait X % ? ». Scénarios fixes **−10 %, −30 %, −50 %**
(`STRESS_DROPS`).

#### Algorithme exact

Service (`stressTest()`) :

1. `analyticsDAO.findHoldingRowsByUser(userId)` — une requête SELECT
   (`wa.quantity > 0`, wallets ACTIVE).
2. Prix live via `marketService.getPrices(symbols)` ; **repli coût de
   base** (`total_invested`) si prix absent — même règle que les snapshots.
3. Partition : `isCash(symbol)` (uniquement `"USD"`) → `cash` ; tout le
   reste → `crypto`. **Les stablecoins (USDT…) sont crypto** — test
   `stressTestStablecoinIsShockedAsCrypto` le fige.
4. `PortfolioAnalyticsCalculator.stressTest(cash, crypto)` :

```
current  = cash + crypto
pour chaque drop s ∈ {10, 30, 50} :
    shockedCrypto = crypto × (1 − s/100)      // drop.movePointLeft(2)
    V_scenario    = cash + shockedCrypto      // cash JAMAIS choqué
    loss          = current − V_scenario      // = crypto × s/100
```

`BigDecimal`, scale 8, `HALF_UP` ; `null` → `ZERO` (`nz`).

#### Exemple illustratif

Cash USD = 4 000 $, BTC = 6 000 $ → `current = 10 000`.
Scénario −30 % : `shockedCrypto = 6000 × 0.7 = 4200`,
`V = 4000 + 4200 = 8200`, `loss = 1800`. (Identique au test
`stressTestMixedPortfolio`.)

#### Garanties read-only

- Aucun `INSERT/UPDATE` dans le chemin `stressTest()` — vérifié par
  `stressTestIsReadOnly` (compte snapshots + transactions avant/après).
- La page analytics peut créer un **snapshot throttlé** via
  `ensureRecentSnapshot()` — comportement pré-existant de l'analytics,
  indépendant du calcul de stress.
- UI : la carte affiche valeur actuelle, cash, crypto, puis les 3 lignes
  scénario avec « Est. loss » en rouge `#E5786D` et la mention
  « Hypothetical scenario only ».

---

### 3.10 Objectifs d'investissement

**Fichiers** : `service/InvestmentGoalService(Impl)`,
`dao/InvestmentGoalDAO`, table `investment_goals`, section « Investment
goals » d'`analytics.fxml`.

- Objectif : `name`, `target_amount_usd > 0` (contrainte CHECK),
  `target_date` optionnelle, `achieved_notified` flag.
- CRUD par utilisateur (`goalsArePrivatePerUser`).
- Progression = valeur actuelle du portefeuille vs cible.
- **Notification unique** : quand la cible est atteinte pour la première
  fois → notification SYSTEM « Goal reached » + `achieved_notified=1` —
  jamais de spam (`concurrentListGoalsProduceSingleNotification`,
  `reachedGoalCreatesOneTimeNotification`).

---

### 3.11 Historique des transactions

**Fichiers** : `fxml/pages/transactions.fxml`,
`controller/TransactionsController.java`,
`service/TransactionHistoryServiceImpl.java`, `dao/TransactionDAO`.

- Types : `DEPOSIT` (dépôt de départ), `BUY`, `SELL`, `SWAP_BUY`,
  `SWAP_SELL`, `SEND`, `RECEIVE` (+ types ENUM prévus `WITHDRAW`, `FEE`,
  `ADJUSTMENT`, `PENDING/CANCELLED` — non produits par les flux actuels).
- Chaque trade = ligne(s) `transactions` avec `transaction_uuid` (UUID
  unique, idempotence), `price_per_unit`, `total_amount`, `fee_amount`,
  `fee_currency`, `status`, `is_demo=1`, `description`, `metadata_json`.
- Filtrage par type/wallet/période + pagination (`TransactionHistoryServiceImplTest`).
- Libellés via `utils/TransactionLabels` (ex. « deposit » → « Virtual
  starting funds »).

---

### 3.12 Notifications et centre d'activité

**Fichiers** : `fxml/pages/notifications.fxml`,
`controller/NotificationsController.java`,
`controller/NotificationBadgeSubscription.java`,
`service/NotificationService(Impl)`, `service/NotificationEvents.java`,
`dao/NotificationDAO`, table `notifications`.

- **Producteurs** : trades (succès uniquement), transferts, création/
  suppression de wallet, changement de mot de passe (SECURITY),
  suspension/réactivation admin, objectif atteint, échecs de notification
  isolés.
- **Cycle de vie UI** : `NotificationBadgeSubscription` enregistre un
  listener sur `NotificationEvents` au login et le retire au logout —
  `NotificationBadgeSubscriptionTest` couvre register/unregister,
  lifecycle login/logout, événements en vol après désinscription
  (`inFlightEventAfterUnregisterIsIgnored`).
- **Post-commit** : les notifications sont émises **après** le commit DB
  (`notifyTradeQuietly`), dans un `try/catch` — un échec d'insert ne peut
  pas invalider une opération déjà commitée
  (`notificationFailureNeverFailsCommittedTrade`).
- Centre d'activité : filtres type/catégorie/lu-non lu, recherche
  titre+message, pagination stable, marquer lu / tout marquer lu,
  badge non lu synchronisé.

---

### 3.13 Administration

**Fichiers** : `fxml/pages/admin/*.fxml` (dashboard, users, cryptos,
transactions, audit), `controller/Admin*Controller.java`,
`AuditLogsController.java`, `service/AdminService(Impl)`,
`dao/StatsDAO`, `dao/AuditDAO`.

`AdminServiceImpl` : **chaque méthode publique commence par
`Authorization.requireAdmin()`** — l'autorisation est dans le service,
indépendante de la navigation. `AdminServiceImplTest` le prouve
(`unauthenticatedCallsAreDenied`, `regularUserIsDenied`).

Implémenté :

- **Dashboard** : statistiques plateforme (`AdminStats` via `StatsDAO`).
- **Users** : liste, recherche, `setUserStatus` (ACTIF/SUSPENDU) —
  **transaction unique** : changement de statut + audit atomiques ;
  impossible de suspendre un ADMIN ou soi-même
  (`suspendWritesStatusAndAuditAtomically`, `cannotSuspendAdminOrSelf`).
- **Cryptos** : catalogue en lecture (`listCryptocurrencies`).
- **Transaction Monitor** : `listTransactions(type, userId, offset, limit)`
  + `countTransactions` — ledger plateforme paginé et filtré.
- **Audit logs** : `recentAuditLogs(limit)`.

**Explicitement NON implémenté** (vérifié dans `AdminService`) : gestion
des rôles (promouvoir/rétrograder USER↔ADMIN) et gestion des prix crypto —
le catalogue est en lecture seule. Ce ne sont pas des placeholders : la
surface admin est volontairement limitée.

---

## 4. Base de données

### 4.1 Vue d'ensemble

MariaDB / MySQL, moteur **InnoDB** (transactions ACID, clés étrangères,
verrous). Schéma complet dans `database/cryptovault_db.sql` ; migrations
`007_usd_cash_asset.sql` et `008_portfolio_analytics.sql` (idempotentes,
`ON DUPLICATE KEY UPDATE` / `IF NOT EXISTS`). Précision financière :
`DECIMAL(30,18)` pour les quantités, `DECIMAL(30,8)` pour les montants —
jamais de `FLOAT/DOUBLE`.

### 4.2 Tables

#### `users`

| Colonne | Type | Rôle |
|---|---|---|
| id | BIGINT UNSIGNED PK AI | identifiant |
| username | VARCHAR(50) | **UNIQUE** |
| email | VARCHAR(150) | **UNIQUE**, login |
| password_hash | VARCHAR(255) | BCrypt coût 12 |
| full_name | VARCHAR(150) NULL | |
| role | ENUM('USER','ADMIN') DEFAULT 'USER' | RBAC |
| status | ENUM('ACTIVE','SUSPENDED','PENDING') | suspension admin |
| avatar_url | VARCHAR(500) NULL | non exploité par l'UI actuelle |
| failed_login_attempts | INT DEFAULT 0 | compteur lockout |
| locked_until | DATETIME NULL | fin de verrouillage |
| last_login_at | DATETIME NULL | |
| created_at / updated_at | TIMESTAMP | audit temporel |

Utilisée par : `UserDAOImpl`, `AuthServiceImpl`, `AdminServiceImpl`.

#### `wallets`

| Colonne | Type | Rôle |
|---|---|---|
| id | PK | |
| user_id | FK → users ON DELETE CASCADE | propriétaire |
| name | VARCHAR(100) | **UNIQUE(user_id,name)** |
| wallet_type | ENUM('SPOT','STAKING','SAVINGS') | |
| is_default | TINYINT(1) | un seul défaut par user (logique service) |
| status | ENUM('ACTIVE','ARCHIVED') | |

#### `cryptocurrencies`

| Colonne | Type | Rôle |
|---|---|---|
| id | PK | |
| symbol | VARCHAR(20) | **UNIQUE** |
| name | VARCHAR(100) | |
| gecko_id | VARCHAR(60) NULL **UNIQUE** | id CoinGecko ; `NULL` = USD cash → exclu des appels API |
| logo_url | VARCHAR(500) NULL | |
| is_active / is_featured / sort_order | | catalogue admin |

Seed : 10 cryptos + **USD** (`gecko_id NULL`, migration 007).

#### `wallet_assets`

Soldes par wallet/crypto : `quantity DECIMAL(30,18) CHECK >= 0`,
`avg_buy_price DECIMAL(30,8)`, `total_invested DECIMAL(30,8)`,
`UNIQUE(wallet_id, crypto_id)`, FK wallet CASCADE / crypto RESTRICT.

`avg_buy_price = total_invested / quantity` — **coût de base moyen**,
base du P/L réalisé et latent.

#### `transactions`

`transaction_uuid CHAR(36) UNIQUE` (idempotence), `user_id`, `wallet_id`,
`crypto_id`, `counter_crypto_id` (jambe swap, SET NULL), `type` ENUM,
`quantity`, `price_per_unit`, `total_amount`, `fee_amount`,
`fee_currency`, `status`, `is_demo TINYINT DEFAULT 1`, `description`,
`metadata_json JSON`, timestamps. CHECK `quantity > 0`.
FKs : user/wallet/crypto **RESTRICT** (pas de suppression en cascade des
historiques financiers).

#### `watchlist`

`UNIQUE(user_id, crypto_id)` — anti-doublon ; `alert_price_up/down`
(colonnes présentes, fonctionnalité d'alerte **non implémentée**).

#### `price_history`

`crypto_id`, `price_usd`, `market_cap_usd`, `volume_24h_usd`,
`change_24h_pct`, `recorded_at` — cache persistant pour le fallback
hors-ligne et les charts.

#### `notifications`

`user_id` CASCADE, `type` ENUM('TRANSACTION','PRICE_ALERT','PRICE_MOVEMENT',
'SYSTEM','SECURITY'), `title`, `message`, `reference_id`, `is_read`,
`created_at`. Index `(user_id,is_read)` pour le badge.

#### `audit_logs`

`actor_user_id` (SET NULL), `actor_username`, `action`, `entity_type`,
`entity_id`, `details_json`, `ip_address`, `created_at` — piste
d'audit des actions sensibles (logins, suspensions, trades).

#### `portfolio_snapshots` (migration 008)

`user_id` CASCADE, `total_value_usd`, `invested_usd`, `asset_count`,
`recorded_at` — index `(user_id, recorded_at)` pour les séries.

#### `investment_goals` (migration 008)

`user_id` CASCADE, `name`, `target_amount_usd CHECK > 0`, `target_date`,
`achieved_notified` (anti-double-notification).

### 4.3 L'USD comme pseudo-actif

La table `wallet_assets.crypto_id` exige une ligne `cryptocurrencies`.
Plutôt qu'une table cash séparée, le projet seede **USD** avec
`gecko_id NULL` : les appels CoinGecko filtrent les `gecko_id NULL`, le
prix est fixé à **1,00 $** dans `MarketServiceImpl`, et USD circule dans
les `wallet_assets` comme n'importe quel solde — transferts, BUY (source),
SELL/SWAP (destination) fonctionnent sans cas particulier.

```mermaid
erDiagram
    users ||--o{ wallets : possede
    users ||--o{ transactions : initie
    users ||--o{ watchlist : suit
    users ||--o{ notifications : recoit
    users ||--o{ portfolio_snapshots : valorise
    users ||--o{ investment_goals : definit
    users ||--o{ audit_logs : agit
    wallets ||--o{ wallet_assets : contient
    wallets ||--o{ transactions : concerne
    cryptocurrencies ||--o{ wallet_assets : cote
    cryptocurrencies ||--o{ transactions : est_l_objet
    cryptocurrencies ||--o{ watchlist : est_suivi
    cryptocurrencies ||--o{ price_history : cote
    cryptocurrencies ||--o{ transactions : contre_leg
```

### 4.4 Intégrité et migrations

- FK `ON DELETE CASCADE` pour les données utilisateur (wallets, assets,
  watchlist, notifications, snapshots, goals) ; `RESTRICT` pour les
  transactions (l'historique financier survit) ; `SET NULL` pour
  `actor_user_id`/`counter_crypto_id`.
- CHECK constraints : `quantity >= 0`, `total_invested >= 0`,
  `quantity > 0` (transactions), `target_amount_usd > 0`.
- Migrations idempotentes ; le schéma de test `cryptovault_test` est
  reconstruit depuis **les mêmes fichiers SQL** que la prod
  (`TestDatabase.applySql`) — pas de dérive possible.

---

## 5. Intégration CoinGecko

### 5.1 Pourquoi CoinGecko ?

API REST **publique, sans clé**, endpoints complets (markets, global,
détail, chart, prix groupés), tolerant le low-volume. Base URL :
`AppConfig.coingeckoBaseUrl()` → `https://api.coingecko.com/api/v3`.

### 5.2 Endpoints réellement appelés (`CoinGeckoClientImpl`)

| Endpoint | Usage | Paramètres notables |
|---|---|---|
| `/simple/price?ids=…&vs_currencies=usd&include_24hr_change=true` | prix groupés pour valorisation | ids = gecko_id des holdings |
| `/coins/{geckoId}` | détail coin | `localization=false`, `tickers=false`, `market_data=true`, `community_data=false`, `developer_data=false` |
| `/coins/markets?vs_currency=usd&ids=…` | listings market | `price_change_percentage=1h,24h,7d`, `sparkline=false`, per_page=250 |
| `/global` | stats mondiales | capitalisation, volume, dominance BTC, variation 24h |
| `/coins/{geckoId}/market_chart` | historique prix | `vs_currency=usd`, `days=N` |

Parsing : **Gson** (`JsonParser`/`JsonObject`) vers les modèles
`CoinMarketData`, `CoinDetail`, `GlobalStats`, `CoinPrice`, `PricePoint`.
Transport : `java.net.http.HttpClient` avec `connectTimeout` et
`request.timeout(REQUEST_TIMEOUT)` — timeouts explicites.

### 5.3 Gestion des pannes et cache (`MarketServiceImpl`)

Trois niveaux de caches distincts :

| Cache | TTL | Contenu |
|---|---|---|
| Prix (`cache` + `cacheTimestamp`) | **60 s** (`CACHE_TTL_MS`) | `Map<symbol, CoinPrice>` |
| Overview (`getMarketOverview`) | **120 s** (`OVERVIEW_TTL_MS`) | `MarketOverview` complet + flag stale |
| Détail (`getCoinDetail`) | **300 s** (`DETAIL_TTL_MS`) | `CoinDetail` par symbole |

Stratégie `getPrices(symbols)` :

1. USD → prix fixe `1.00` (jamais d'appel API).
2. Cache frais → retour immédiat.
3. API OK → fetch, merge cache, **persiste dans `price_history`**.
4. API KO → `stale = true` → sert le cache mémoire (tout âge) → sinon les
   dernières lignes `price_history` → sinon map vide (l'appelant applique
   le repli coût de base).

`isStale()` expose le flag → l'UI affiche le badge « cached/stale ».
`getMarketChart`/`coinPriceSeries` propagent les erreurs (pas de cache
caché) ; les charts sont du **vrai historique** (API ou `price_history`).

### 5.4 Limites

- Rate limits du plan public CoinGecko (l'app est « low-volume » : cache
  60 s–5 min, appels groupés).
- Pas de clé API → quotas plus stricts ; `MarketDataException` sur HTTP
  non-2xx/JSON invalide/timeout.
- `market_cap_usd`/`volume` de `price_history` sont nullables — la table
  tolère les champs absents.

---

## 6. Sécurité

| Mécanisme | Menace | Implémentation | Limite honnête |
|---|---|---|---|
| **BCrypt coût 12** | vol de hash / brute force | `PasswordHasher` (`at.favre.lib.crypto.bcrypt`) ; `hashToString(COST, chars)` ; sel aléatoire → même mot de passe = hash différent | BCrypt ne protège pas contre un mot de passe faible — d'où `PasswordValidator` |
| **PreparedStatement** | injection SQL | 100 % des DAO utilisent `prepareStatement` + `setX` — jamais de concaténation | Ne protège pas les injections logiques (autorisations) — d'où RBAC |
| **RBAC service-level** | contournement UI / IDOR | `Authorization.requireAuthenticated/requireAdmin` en tête de **chaque** méthode de service ; `ownedWallet`/`findByUser` filtrent par `user_id` | Un bug dans un service pourrait oublier le check — d'où tests `*IsolatedPerUser`, `foreignWalletRejected` |
| **Session** | vol de session | `SessionManager` en mémoire volatile, `withoutCredentials()` retire le hash | **Volatile** : logout/restart = nouvelle auth ; pas de persistance serveur ni de refresh token — choix desktop assumé |
| **Lockout** | brute force | 5 échecs → `locked_until = +15 min`, vérifié avant le hash | Fenêtre de 15 min glissante ; pas de CAPTCHA |
| **Anti-énumération** | découverte d'emails | `DUMMY_HASH` verify sur email inconnu (timing égalisé) | Les messages d'erreur restent identiques (`InvalidCredentialsException` pour les deux cas) |
| **Audit** | repudiation | `audit_logs` : LOGIN_*, USER_REGISTER, USER_SUSPEND, TRADE_*, LOGOUT… | `ip_address` existe en schéma mais n'est pas renseigné par les appels actuels |
| **Transactions DB** | soldes incohérents | `setAutoCommit(false)` + `FOR UPDATE` + commit/rollback | Verrouillage ligne = granularité wallet ; pas de SERIALIZABLE global |
| **Secrets** | fuite credentials | `db.properties` git-ignoré, jamais packagé ; `db.properties.example` = placeholders ; `AppConfig` =sysprops > fichiers > défauts | Défauts XAMPP (root/vide) commodes pour un usage local — à durcir en prod |
- **DevMode** : tous les hooks (`devlogin`, `snapshot`, `page`…) exigent
  `-Dcryptovault.dev=true` ; `DevModeTest` le vérifie.
- **TestDatabase guard** : `AssertionError` si la base résolue ≠
  `cryptovault_test` — les tests ne peuvent pas toucher `cryptovault_db`.
- **AdminBootstrap** : mot de passe lu en interactif (console), jamais en
  argument — testé.

Ce qui n'est **pas** protégé : pas de HTTPS (local), pas de chiffrement au
repos, pas de rate-limit applicatif sur les endpoints (n/a desktop), pas
de 2FA.

---

## 7. Interface utilisateur et design

### 7.1 Stack UI

JavaFX 21 + FXML + CSS. `MainApp` charge `login.fxml` (ou `main.fxml` si
devlogin) ; `MainController` possède le `StackPane` hôte + sidebar
(`SidebarItem` custom) + header (titre, breadcrumb, badge notif). Thème
**Obsidian & Gold** : `css/theme.css` (~990 lignes), `auth.css` ; palette
`#0B0B0C` fond, `#141416` surfaces, `#2C2A26` bordures, `#D4AF6A` or,
`#F4EFE6` texte, `#9C968B` muted, `#5FBF8F`/`#E5786D` succès/danger. Pas
de gradients ni glow. Typographie : **Cormorant Garamond** (titres, gros
montants) + **Manrope** (UI) — 6 TTF embarqués dans
`resources/fonts/` avec licences OFL, chargés dans `MainApp` par
`Font.loadFont` (JavaFX `@font-face` ne gère pas les graisses).

### 7.2 Composants réutilisables (`components/`)

`StatCard` (titre/valeur/sous-texte/accent), `PrimaryButton`,
`SecondaryButton`, `SectionHeader`, `SidebarItem`, `SearchField`,
`EmptyState`, `LoadingIndicator`, `CryptoCard`, `TransactionRow`,
`NotificationItem`.

### 7.3 États UI

Chaque page gère : `ProgressIndicator` de chargement, label vide
(`empty-state`), message d'erreur, badge stale. Les tables utilisent
`UNCONSTRAINED_RESIZE_POLICY` (colonnes lisibles, scroll horizontal) et
l'anti-troncature par tooltips (wallet names…). Formatage :
`Locale.US` forcé partout (dates, nombres, devise) — un seul locale.

---

## 8. Configuration et exécution

### 8.1 Stack et versions

Java **21**, JavaFX **21.0.5**, Maven **3.9.16**, MariaDB **10.4+**,
Gson, `at.favre.lib:bcrypt`, JUnit 5. `pom.xml` : `maven-compiler-plugin`
release 21, `javafx-maven-plugin` (mainClass `com.cryptovault.MainApp`,
options `-Dcryptovault.*` propagées), `surefire` avec
`-Dcryptovault.db.name=cryptovault_test`, `maven-jar-plugin` (manifest
mainClass).

### 8.2 Configuration (`AppConfig`)

Ordre de résolution : `-Dcryptovault.db.*` sysprops → `./config/db.properties`
→ `./db.properties` → `~/.cryptovault/db.properties` → classpath
`/db.properties` (dev uniquement) → **défauts XAMPP**
(`localhost:3306`, `cryptovault_db`, `root`, mot de passe vide).
`jdbcUrl()` = `jdbc:mariadb://host:port/db?useSSL=false&…&maxPoolSize=N`.
Overrides trading : `trade.fee.rate` (0,001), `trade.quote.ttl.seconds`
(60), `trade.price.tolerance` (0,005) — lisibles en sysprops ou
`db.properties`.

### 8.3 Démarrage

```powershell
$env:JAVA_HOME = "C:\Users\ILIOU\tools\jdk-21.0.13.1+2"
mvn clean compile
mvn javafx:run            # lance l'app (login screen)
mvn clean package         # target/cryptovault-1.0.0.jar (thin JAR)
mvn -q exec:java -Dexec.mainClass="com.cryptovault.MainApp" -Dexec.args="--check-db"
```

`MainApp.main` : `--check-db` → test connexion headless ; sinon
`DatabaseManager.getDataSource()` (pool `MariaDbDataSource`), fonts
bundlées, puis `start(Stage)` → `login.fxml` sauf hooks dev.

### 8.4 Pourquoi un thin JAR ?

`maven-jar-plugin` emballe **uniquement** `target/classes` + ressources —
aucun shade/jlink. Le JAR (~900 Ko) ne contient ni JavaFX, ni driver
MariaDB, ni Gson : il **n'est pas autonome**. Le lancement documenté est
`mvn javafx:run` (le plugin résout le classpath complet) ou un classpath
explicite. C'est une **limitation assumée et documentée** dans le README.

### 8.5 Hooks de dev (inertes sans `-Dcryptovault.dev=true`)

`cryptovault.screen` (login/register/main), `devlogin=email:pass`,
`page=<file>`, `coin=<SYM>`, `size=WxH`, `snapshot=<path.png>`,
`snapshot.delay=<ms>` — utilisés pour les tests visuels automatisés ;
`DevModeTest` vérifie qu'ils sont inertes par défaut.

---

## 9. Tests et assurance qualité

### 9.1 Inventaire

**281 tests, 0 échec, 0 erreur, 0 ignoré** (`mvn clean test`, mesuré).
Répartition :

| Fichier | Tests | Type |
|---|---|---|
| `AuthServiceImplTest` | 22 | intégration DB |
| `AdminServiceImplTest` | 8 | intégration + authz |
| `PortfolioAnalyticsServiceImplTest` | 22 | intégration + stub prix |
| `PortfolioAnalyticsCalculatorTest` | 19 | unitaire pur |
| `PortfolioServiceImplTest` | 8 | intégration |
| `PortfolioCalculatorTest` | 11 | unitaire pur |
| `TradingServiceImplTest` | 24 | intégration + horloge simulée (`advanceSeconds`) |
| `WalletServiceImplTest` | 13 | intégration |
| `WalletTransferServiceImplTest` | 12 | intégration + concurrence |
| `WatchlistServiceImplTest` | 7 | intégration |
| `TransactionHistoryServiceImplTest` | 7 | intégration |
| `NotificationServiceImplTest` | ~15 | intégration |
| `InvestmentGoalServiceImplTest` | 10 | intégration |
| `MarketServiceImplTest` | 13 | intégration + API stubée |
| `MarketQueryTest` | 18 | unitaire pur |
| `TradingFeeServiceImplTest` (×2 packages) | 12 | unitaire pur |
| `FxmlLoadTest` | 3 | charge tous les FXML user+admin |
| `TestDatabaseGuardTest` | 4 | isolation DB |
| `PasswordHasherTest`, `EmailValidatorTest`, `PasswordValidatorTest`, `DevModeTest`, `TransactionLabelsTest`, `AdminBootstrapTest` (6), `NotificationBadgeSubscriptionTest` (~11) | ~50 | unitaire |

### 9.2 Isolation

`TestDatabase.ensureReady()` crée/migre `cryptovault_test` depuis les
**mêmes fichiers SQL** que la prod ; `requireTestDatabase()` jette un
`AssertionError` si le nom résolu n'est pas `cryptovault_test` — avant
toute écriture. Surefire force `-Dcryptovault.db.name=cryptovault_test`.
`cryptovault_db` n'est **jamais** touchée par les tests.

### 9.3 Ce que prouvent / ne prouvent pas les tests

**Prouvent** : formules financières exactes (BigDecimal/HALF_UP),
autorisation service-level, atomicité/rollback, verrous concurrents,
lockout, isolation multi-user, fallback prix, read-only du stress test,
chargement FXML.

**Ne prouvent pas** : le rendu visuel (pas de tests UI screenshot —
`FxmlLoadTest` ne fait que charger), la latence réelle de l'API, le
comportement sous charge réelle, l'aspect visuel du thème. Les prix
marché sont **stubbés** — jamais de fausses données présentées comme
réelles.

---

## 10. Inventaire technique des classes

> Package racine : `com.cryptovault`. « Appelée par » = couche au-dessus.

### 10.1 Cœur applicatif

| Classe | Fichier | Responsabilité / méthodes clés | Appelée par | Tests |
|---|---|---|---|---|
| `MainApp` | `MainApp.java` | Point d'entrée `main`/`start` ; `--check-db` ; charge fonts ; routes login/main | JVM | — |
| `AppConfig` | `config/AppConfig.java` | Config externalisée : `dbHost/dbPort/dbName/dbUser/dbPassword/dbPoolMax/jdbcUrl/coingeckoBaseUrl/tradeFeeRate/tradeQuoteTtlSeconds/tradePriceTolerance` | tous les services/DAO | — |
| `DatabaseManager` | `database/DatabaseManager.java` | Pool `MariaDbDataSource` ; `getConnection()` ; `testConnection()` → `ConnectionInfo` | tous les DAO/services | via tests |
| `SessionManager` | `security/SessionManager.java` | Session volatile : `login/logout/currentUser/isAuthenticated/refresh` | Auth, Authorization, services | — |
| `Authorization` | `security/Authorization.java` | `requireAuthenticated`, `requireRole`, `requireAdmin`, `isAdmin` | tous les services | — |
| `PasswordHasher` | `security/PasswordHasher.java` | `hash`/`verify` BCrypt coût 12 ; tolère les hashes malformés | AuthServiceImpl | `PasswordHasherTest` |
| `NavigationService` | `navigation/NavigationService.java` | Routeur : `enum Page`, `navigate`, `navigateToCoin/Trade`, `consumePending*` | MainController, controllers | — |
| `Navigable` | `navigation/Navigable.java` | Interface `setNavigation` pour injection | NavigationService | — |
| `DevMode` | `utils/DevMode.java` | `isEnabled()` = `-Dcryptovault.dev=true` | MainApp, controllers | `DevModeTest` |
| `AdminBootstrap` | `utils/AdminBootstrap.java` | CLI : prompt mot de passe → BCrypt → upsert ADMIN | manuel | `AdminBootstrapTest` |
| `TransactionLabels` | `utils/TransactionLabels.java` | Libellés d'affichage des types de tx | TransactionsController | `TransactionLabelsTest` |

### 10.2 Services (interfaces + impl)

| Service | Impl | Rôle / méthodes clés |
|---|---|---|
| `AuthService` | `AuthServiceImpl` | `register/login/logout/changePassword/validateSession` ; lockout, audit, $10k départ |
| `WalletService` | `WalletServiceImpl` | CRUD wallets, défaut exclusif, règles de suppression, `listWallets/walletDetail` |
| `WalletTransferService` | `WalletTransferServiceImpl` | `transfer` : verrous FOR UPDATE ordonnés, SEND+RECEIVE atomiques |
| `TradingService` | `TradingServiceImpl` | `validate/createQuote/executeQuote/recentTrades/tradableCoins/cashBalance` ; quotes TTL+dérive ; execBuy/Sell/Swap |
| `TradingFeeService` | `TradingFeeServiceImpl` | `feeFor(notional)`/`rate()` ; 0,1 % défaut, HALF_UP scale 8 |
| `PortfolioService` | `PortfolioServiceImpl` | `getSummary` : valeur/investi/P&L latent via `PortfolioCalculator` |
| `PortfolioAnalyticsService` | `PortfolioAnalyticsServiceImpl` | `getAnalytics/recordSnapshot/ensureRecentSnapshot/snapshotHistory/portfolioSeries/benchmark/stressTest` |
| `MarketService` | `MarketServiceImpl` | `getPrices/getMarketOverview/getCoinDetail/getMarketChart/coinPriceSeries/isStale` ; caches TTL + fallbacks |
| `WatchlistService` | `WatchlistServiceImpl` | `add/remove/watchlistQuotes` ; anti-doublon, isolation user |
| `TransactionHistoryService` | `TransactionHistoryServiceImpl` | `list` avec filtres type/wallet/dates + pagination |
| `NotificationService` | `NotificationServiceImpl` | `notify/list/markRead/markAllRead/unreadCount` ; validation destinataire |
| `InvestmentGoalService` | `InvestmentGoalServiceImpl` | CRUD goals + notification unique « reached » |
| `AdminService` | `AdminServiceImpl` | `listUsers/listCryptocurrencies/dashboardStats/listTransactions/countTransactions/recentAuditLogs/setUserStatus` — tout `requireAdmin` |

### 10.3 Calculateurs purs (sans I/O)

| Classe | Rôle |
|---|---|
| `PortfolioCalculator` | `valueOf/profitOf/pctOf/enrichWithPrices/sumValue/sumInvested` — valorisation unifiée (prix ou coût de base) |
| `PortfolioAnalyticsCalculator` | `totalPl/returnPct/allocation/diversificationScore/concentrationPct/periodReturnPct/volatilityPct/alignBenchmark/stressTest/categoryOf/isCash/isStablecoin` |
| `MarketQuery` | `filter/search/sort/paginate` sur `CoinMarketData`, `SortKey` enum |

### 10.4 API

| Classe | Rôle |
|---|---|
| `CoinGeckoClient` | Interface : `fetchPrices`, `fetchMarketChart`, `fetchMarkets`, `fetchGlobal`, `fetchCoinDetail` |
| `CoinGeckoClientImpl` | `java.net.http` + Gson ; timeouts ; `MarketDataException` sur erreur |
| `MarketDataException` | Exception métier API |

### 10.5 DAOs (interface + impl JDBC)

`UserDAO`, `WalletDAO`, `WalletAssetDAO`, `CryptoDAO`, `TransactionDAO`,
`WatchlistDAO`, `PriceHistoryDAO`, `NotificationDAO`, `AuditDAO`,
`AnalyticsDAO`, `InvestmentGoalDAO`, `StatsDAO` — chaque impl utilise
`DatabaseManager.getConnection()` + `PreparedStatement` ; méthodes
`*ForUpdate` pour les verrous (`findByIdForUpdate`,
`findAssetForUpdate`, `findByUserForUpdate` ordre d'id).

### 10.6 Contrôleurs

`LoginController`, `RegisterController`, `MainController` (shell+sidebar),
`HomeController`, `DashboardController` (portfolio), `MarketController`,
`WatchlistController`, `WalletsController`, `TradingController`,
`AnalyticsController`, `TransactionsController`,
`NotificationsController`, `ProfileController`, `SettingsController`,
`AdminDashboardController`, `AdminUsersController`, `AdminCryptosController`,
`AdminTransactionsController`, `AuditLogsController`,
`NotificationBadgeSubscription`, `PlaceholderController` (nav).

### 10.7 Modèles notables

`User`, `Wallet`, `WalletSummary`, `WalletDetail`, `Cryptocurrency`,
`AssetHolding`, `Transaction`, `CoinMarketData`, `CoinDetail`,
`CoinPrice`, `GlobalStats`, `MarketOverview` (record), `PortfolioSummary`,
`PortfolioAnalytics`, `AllocationSlice`, `PortfolioSnapshot`,
`PricePoint`, `InvestmentGoal`, `Notification`, `AuditLog`, `AdminStats`,
`AnalyticsHoldingRow`, `TradeOrder`, `TradeQuote`, `TradeResult`,
`TradeValidationResult`, `TradingFee` (record, `FEE_SCALE=8`),
`TransferResult`, `StressScenario`/`StressTestResult` (records),
`Role` (USER/ADMIN), `UserStatus` (ACTIVE/SUSPENDED/PENDING).

### 10.8 Exceptions métier

`AuthException`, `InvalidCredentialsException`,
`AccountSuspendedException`, `DuplicateEmailException`,
`InsufficientFundsException`, `PriceChangedException`,
`QuoteExpiredException`, `AccessDeniedException`,
`NotAuthenticatedException`, `MarketDataException`,
`ValidationException` (validation/).

---

## 11. Scénarios d'exécution de bout en bout

### 11.1 Inscription

```mermaid
sequenceDiagram
    actor U as Utilisateur
    participant R as RegisterController
    participant A as AuthServiceImpl
    participant D as UserDAO/WalletDAO/AuditDAO
    participant DB as MariaDB
    U->>R: submit(register.fxml)
    R->>A: register(name,email,pw,pw2)
    A->>A: EmailValidator + PasswordValidator
    A->>D: findByEmail → absent
    A->>A: PasswordHasher.hash (BCrypt 12)
    A->>DB: TX{ INSERT user(USER) + wallet(defaut) + deposit 10k USD + audit }
    DB-->>A: commit
    A-->>R: User sans credentials
    R->>U: navigation → login
```

### 11.2 Connexion

```mermaid
sequenceDiagram
    actor U as Utilisateur
    participant L as LoginController
    participant A as AuthServiceImpl
    participant S as SessionManager
    participant N as NavigationService
    U->>L: login(email,password)
    L->>A: login
    A->>A: findByEmail (ou DUMMY_HASH si absent)
    A->>A: lockedUntil? → AuthException
    A->>A: PasswordHasher.verify
    alt échec
        A->>A: incrementFailedAttempts (+lock à 5)
        A-->>L: InvalidCredentialsException
    else succès
        A->>A: resetFailedAttempts + audit LOGIN_SUCCESS
        A->>S: login(user)
        A-->>L: User
        L->>N: navigate(HOME ou ADMIN_DASHBOARD)
    end
```

### 11.3 Home

```mermaid
sequenceDiagram
    participant H as HomeController
    participant M as MarketServiceImpl
    participant C as CoinGeckoClientImpl
    participant P as PortfolioServiceImpl
    H->>H: Task call()
    par marché
        H->>M: getMarketOverview()
        M->>C: /global + /coins/markets
        C-->>M: JSON → GlobalStats + coins
    and portefeuille
        H->>P: getSummary()
        P->>P: enrichWithPrices (prix ou coût)
    end
    H->>H: Platform.runLater → render stats/movers/top/portfolio
```

### 11.4 Watchlist → détail → trade (deep links)

```mermaid
sequenceDiagram
    participant W as WatchlistController
    participant N as NavigationService
    participant M as MarketController
    participant T as TradingController
    W->>N: navigateToCoin("BTC")
    N->>N: pendingCoinSymbol="BTC"; navigate(MARKET)
    M->>M: loadOverview → consumePendingCoin → openDetail(BTC)
    Note over M: clic Trade → navigateToTrade("BTC")
    N->>T: pendingTradeSymbol="BTC"; navigate(TRADING)
    T->>T: consumePendingTrade → buyCoinBox/sellCoinBox/swapFrom = BTC
```

### 11.5 BUY (devis → exécution)

```mermaid
sequenceDiagram
    actor U as User
    participant T as TradingController
    participant S as TradingServiceImpl
    participant F as TradingFeeServiceImpl
    participant M as MarketServiceImpl
    participant DB as MariaDB
    U->>T: BUY 500 USD → BTC
    T->>S: createQuote(order)
    S->>S: validate + ownedWallet
    S->>M: getPrices(BTC)
    M-->>S: price live (ou stale)
    S->>F: feeFor(500) → 0.50
    S->>S: qty=(500−0.50)/price ; usdDebit=500
    S-->>T: TradeQuote (TTL 60s, snapshot prix)
    U->>T: executeQuote(id)
    T->>S: executeQuote
    S->>M: verifyPricesFresh (dérive ≤0.5%)
    S->>DB: TX{ lock wallet FOR UPDATE → check owner → debit USD → credit BTC (+frais dans coût) → INSERT BUY → audit } commit
    S->>S: notifyTradeQuietly (post-commit)
    S-->>T: TradeResult
```

### 11.6 SELL / SWAP

Identique à BUY jusqu'à `executeInTransaction`, puis :

- **SELL** : `execSell` — vérif solde sous verrou, `costBasisOut = qty ×
avgBuy` (du verrou), `realizedPl = net − costBasisOut`, `total_invested`
réduit proportionnellement, USD `+= net`, `INSERT SELL`.
- **SWAP** : `execSwap` — débit source proportionnel, crédit destination
`total_invested += netValue`, **deux** `INSERT` (`SWAP_SELL` + `SWAP_BUY`,
même `trade_group`, `counter_crypto_id` croisé), P/L sur la jambe source
uniquement.

### 11.7 Transfert wallet

```mermaid
sequenceDiagram
    participant W as WalletTransferServiceImpl
    participant DB as MariaDB
    W->>W: validations (wallets ≠, montant >0, propriétaire)
    W->>DB: TX{ lock wallet A FOR UPDATE, lock wallet B FOR UPDATE (ordre id) }
    W->>DB: lock asset source → solde suffisant?
    W->>DB: update source −amount / upsert dest +amount (coût reporté)
    W->>DB: INSERT SEND + RECEIVE (même groupe)
    W->>DB: audit → commit
    W->>W: notify (post-commit)
```

### 11.8 Snapshot + analytics + stress test

```mermaid
sequenceDiagram
    participant A as AnalyticsController
    participant S as PortfolioAnalyticsServiceImpl
    participant C as PortfolioAnalyticsCalculator
    participant D as AnalyticsDAO
    A->>S: ensureRecentSnapshot()
    S->>D: latestSnapshot → >15min ? recordSnapshot() : skip
    A->>S: getAnalytics() → holdings + prix → calculs (P&L, returnPct, allocation, risque, benchmark)
    A->>S: stressTest()
    S->>D: findHoldingRowsByUser (SELECT only)
    S->>S: prix live ou coût de base ; partition USD vs crypto
    S->>C: stressTest(cash, crypto) → 3 scénarios pures
    C-->>A: StressTestResult → renderStress (lecture seule)
```

### 11.9 Objectif atteint → notification

`InvestmentGoalServiceImpl` : à chaque évaluation, pour chaque goal non
notifié dont `portefeuille ≥ target` → `notifyGoalReached` (INSERT
notification SYSTEM) + `achieved_notified=1` dans la même transaction —
atomique, une seule fois même en concurrence.

### 11.10 Admin suspend un user

`AdminServiceImpl.setUserStatus(userId, SUSPENDED)` :
`requireAdmin()` → vérifications (pas ADMIN, pas soi-même) →
`UPDATE users.status` + `INSERT audit_logs(USER_SUSPEND)` **même
transaction** → commit. La session du suspendu est purgée à la prochaine
`validateSession()` (statut revérifié à chaque appel).

---

## 12. Préparation à la soutenance

### 12.A Introduction orale (2 minutes)

> « CryptoVault est une application desktop de gestion de portefeuille et
> de trading de cryptomonnaies **simulé**. Elle répond à un besoin :
> suivre un portefeuille multi-actifs avec des cours réels sans jamais
> risquer d'argent réel. Technologiquement, c'est du Java 21, JavaFX 21
> pour l'interface, MariaDB pour la persistance, et l'API publique
> CoinGecko pour les cours — sans clé API.
>
> L'architecture suit une séparation stricte Controllers → Services →
> DAOs : les contrôleurs ne font que de l'UI, les services portent toute
> la logique métier et l'autorisation, les DAO ne contiennent que du SQL
> en PreparedStatement. Tous les montants utilisent BigDecimal — jamais
> de double pour la finance.
>
> Côté fonctionnalités : un home d'overview marché, un explorateur de
> cryptos complet avec détails et graphiques, une watchlist, des
> portefeuilles multiples avec transferts internes, un moteur de trading
> à deux temps — devis puis exécution — avec frais de 0,1 %, analytics
> financières avec benchmark BTC et un test de stress en lecture seule,
> plus un espace admin pour la gestion des comptes et l'audit.
>
> Côté sécurité : BCrypt coût 12, verrouillage après 5 échecs, RBAC
> vérifié dans les services — pas seulement dans l'UI — et 281 tests
> automatisés sur une base de test isolée. Point important : c'est une
> simulation — aucun argent réel, aucune transaction blockchain. »

### 12.B Déroulé de présentation (10 minutes)

1. **Introduction (1 min)** : le projet, le « pourquoi », la simulation.
2. **Problématique & objectifs (1 min)** : portefeuille multi-actifs sans
   risque ; objectifs = centralisation, moteur d'ordres fidèle, indicateurs
   fiables, séparation des rôles.
3. **Architecture (2 min)** : schéma 3 couches, `NavigationService`,
   `SessionManager`, pourquoi pas de SQL dans les contrôleurs, calculateurs
   purs testables.
4. **Base de données (1,5 min)** : 11 tables, `wallet_assets` + coût de
   base, USD pseudo-actif, transactions/metadata_json, contraintes CHECK,
   migrations idempotentes, schéma ER.
5. **Fonctionnalités clés (2,5 min)** : démo rapide — home, market,
   watchlist, wallets/transfert, BUY/SELL/SWAP, analytics+stress, admin.
6. **Sécurité (1 min)** : BCrypt, lockout, RBAC, prepared statements,
   audit, isolation test/prod.
7. **Tests & qualité (0,5 min)** : 281 tests, isolation `cryptovault_test`,
   ce que ça prouve/ne prouve pas.
8. **Limites & conclusion (0,5 min)** : simulation, thin JAR, dépendance
   CoinGecko, perspectives.

### 12.C Questions/réponses — 60 questions prévisibles

#### Java

1. **Pourquoi Java 21 ?** LTS avec support long, `BigDecimal` natif pour
   la finance, `java.net.http.HttpClient` moderne pour l'API, pattern
   matching et records pour les DTO.
2. **À quoi servent les records ?** `MarketOverview`, `TradeQuote`,
   `StressTestResult`, `TradingFee`… : immutabilité gratuite, `equals`/
   `hashCode`/`toString` auto — parfait pour des DTO transportés entre
   couches sans logique.
3. **`var` est-il utilisé ?** Ponctuellement dans les tests ; le code
   principal privilégie les types explicites pour la lisibilité.
4. **Comment gérez-vous les exceptions ?** Exceptions métier dédiées
   (`InsufficientFundsException`, `QuoteExpiredException`…) héritant
   d'`AuthException`/`RuntimeException` ; jamais d'`Exception` générique
   avalée — les `catch` vides sont limités aux cas documentés (snapshot,
   notification post-commit).
5. **`Optional` ?** Utilisé dans les DAO (`findById`…) pour les retours
   nullable ; `orElseThrow` pour les invariants.

#### JavaFX

6. **Pourquoi FXML plutôt que du code UI ?** Séparation déclaration/
   logique : le FXML décrit la structure, le contrôleur le comportement —
   permet de modifier le layout sans toucher au code.
7. **`@FXML` et `initialize()` ?** Injection des champs déclarés `fx:id`
   puis `initialize()` câble tables, listeners, chargement initial.
8. **Thread UI ?** Règle JavaFX : jamais d'I/O sur le thread UI — tous
   les appels DB/API partent dans des `Task`/`Thread` et les résultats
   reviennent via `Platform.runLater`/`setOnSucceeded`.
9. **`Platform.runLater` vs `Task.setOnSucceeded` ?** Les deux
   marshalent sur le thread UI ; `setOnSucceeded` est plus sûr car il se
   déclenche même si la task est annulée proprement.
10. **Comment les tables restent lisibles en fenêtre étroite ?**
    `UNCONSTRAINED_RESIZE_POLICY` : les colonnes gardent leur largeur et
    la table scrolle horizontalement au lieu d'écraser les libellés.

#### OOP / architecture

11. **Pourquoi 3 couches ?** Testabilité (calculateurs purs sans I/O),
    sécurité (authz dans les services), maintenabilité (changer CoinGecko
    n'impacte qu'un impl).
12. **Pourquoi des interfaces DAO ?** Inversion de dépendance : les
    services dépendent d'abstractions ; les tests injectent des impl
    alternatives (ex. `StubMarket`).
13. **Héritage vs composition ?** Les modèles sont des POJO autonomes ;
    les services orchestrent par délégation aux DAO/calculators — pas de
    hiérarchie profonde.
14. **`Navigable` ?** Interface minimaliste (`setNavigation`) pour que
    `NavigationService` injecte ses liens profonds sans coupler les
    contrôleurs au routeur concret.

#### Maven

15. **`mvn javafx:run` vs `java -jar` ?** Le plugin javafx résout le
    classpath JavaFX (modules) ; le JAR thin n'embarque pas les deps —
    documenté.
16. **Surefire config ?** `systemPropertyVariables` force
    `cryptovault.db.name=cryptovault_test` — isolation automatique.
17. **`exec:java` pour AdminBootstrap ?** Plugin Maven exécutant une
    classe avec le classpath projet ; le mot de passe est prompté en
    interactif.

#### MariaDB / JDBC / SQL

18. **Pourquoi `PreparedStatement` ?** Paramètres liés → immunité
    injection SQL + réutilisation de plan d'exécution.
19. **`FOR UPDATE` ?** Verrou pessimiste de ligne dans la transaction —
    sérialise les débits sur un même wallet/asset.
20. **Ordre des verrous ?** Transferts : wallets verrouillés par **id
    croissant** → pas d'inter-blocage (deadlock) entre transferts
    simultanés A→B et B→A.
21. **`ON DELETE CASCADE` vs `RESTRICT` ?** Données utilisateur = cascade
    (nettoyage cohérent) ; transactions financières = RESTRICT (l'historique
    ne doit pas disparaître avec un wallet).
22. **`DECIMAL(30,18)` ?** Quantités crypto très petites (satoshis) sans
    perte binaire ; montants en `DECIMAL(30,8)`.
23. **Pool de connexions ?** `MariaDbDataSource` unique dans
    `DatabaseManager` — connexions empruntées par try-with-resources.
24. **Transactions JDBC ?** `setAutoCommit(false)` explicite dans les
    services d'écriture ; `commit`/`rollback` manuels ; jamais de commit
    partiel.

#### Sécurité / auth

25. **Pourquoi BCrypt ?** Lent par conception (coût 12) → résiste au
    brute-force offline ; sel aléatoire par hash.
26. **Pourquoi vérifier le lockout avant le mot de passe ?** Évite un
    oracle temporel : un compte verrouillé ne révèle rien sur le hash.
27. **Anti-énumération ?** `DUMMY_HASH` : un email inconnu subit une
    vérification BCrypt factice → temps de réponse identique.
28. **RBAC où ?** `Authorization.requireAdmin()` dans **chaque** méthode
    `AdminServiceImpl` + `requireAuthenticated` dans les services user +
    filtres `user_id` dans les DAO.
29. **Session volatile, pas de JWT ?** Choix desktop : pas de serveur
    d'API exposé ; la session meurt avec l'app — surface d'attaque
    minimale.
30. **Que se passe-t-il si un compte est suspendu pendant une session ?**
    `validateSession()` revérifie le statut → session purgée à la volée.

#### Calculs financiers

31. **Pourquoi `BigDecimal` ?** `double` = binaire flottant → erreurs
    d'arrondi (0,1 n'est pas exact) ; `BigDecimal` = décimal exact, requis
    pour des montants.
32. **`HALF_UP` ?** Convention comptable : 0,5 arrondi au-dessus —
    déterministe et documenté.
33. **Coût de base ?** `total_invested` par `wallet_assets` ; à l'achat
    il inclut les frais ; à la vente il est réduit **proportionnellement**
    (`qty_vendue × avg_buy_price`).
34. **P/L réalisé ?** `net_proceeds − coût_de_base_sorti`, calculé à
    l'exécution depuis la ligne **verrouillée** — pas l'estimation de la
    quote.
35. **`returnPct` sur quoi ?** Sur le **coût de base investi** (ou
    capital de départ implicite), pas sur le capital initial — documenté
    dans l'UI.
36. **Prix manquant ?** Repli **coût de base** partout (valorisation,
    analytics, stress) — jamais de valeur inventée ; flag
    `priceAvailable=false` → « at cost ».

#### Transactions / concurrence

37. **Anti double-dépense ?** (a) quote à usage unique (machine à états
    `QuoteEntry`), (b) `FOR UPDATE` sur le wallet, (c) contrainte
    `CHECK quantity >= 0`, (d) vérification de solde **sous verrou** à
    l'exécution — pas seulement à la quote.
38. **Rollback ?** Toute exception dans `executeInTransaction` →
    `conn.rollback()` → soldes, lignes tx, audit intacts ; la quote passe
    FAILED (jamais EXECUTED).
39. **Que se passe-t-il si le process crash pendant un trade ?** La
    transaction non commitée est annulée par InnoDB au rollback/timeout —
    pas d'état partiel.
40. **Notifications et atomicité ?** Émises **après** commit, dans un
    `try/catch` — un INSERT notification en échec ne peut pas invalider
    un trade commité.

#### CoinGecko / données marché

41. **Que se passe-t-il si CoinGecko est down ?** `MarketDataException` →
    `MarketServiceImpl` sert le cache mémoire (flag stale) puis
    `price_history` ; l'UI badge « cached » ; le portefeuille reste
    valorisé au coût de base.
42. **Données stale ?** TTL prix 60 s, overview 120 s, détail 300 s ;
    `isStale()` expose le flag ; le trading **exige** des prix frais à
    l'exécution (`verifyPricesFresh`).
43. **Le trading peut-il utiliser un prix périmé ?** Non : quote → snapshot
    prix → à l'exécution re-fetch + dérive ≤ 0,5 % sinon rejet.
44. **Pourquoi persister `price_history` ?** Fallback hors-ligne +
    historique pour les charts et le benchmark BTC.
45. **Rate limits ?** Cache agressif + appels groupés (`/simple/price`
    batch) ; plan public sans clé.

#### Analytics / stress test

46. **Formules analytics ?** Voir §3.8 : `totalPl`, `returnPct`,
    allocation, HHI diversification, volatilité, benchmark aligné ±24 h.
47. **Stress test read-only ?** `stressTest()` ne fait que SELECT + calcul
    pur ; `stressTestIsReadOnly` compte snapshots/transactions avant-
    après ; la page peut créer un snapshot throttlé (comportement
    analytics pré-existant, pas du stress).
48. **USD vs stablecoins dans le stress ?** Seul `USD` est cash ; USDT
    etc. sont crypto → choqués. Test `stressTestStablecoinIsShockedAsCrypto`.
49. **Pourquoi un stress test ?** Montre la sensibilité du portefeuille à
    un krach — hypothetique, pas une prédiction.
50. **Benchmark BTC ?** `alignBenchmark` apparie chaque snapshot au point
    BTC le plus proche dans `price_history`, rejette > 24 h — pas de
    comparaison sur des dates inventées.

#### Tests

51. **Comment isolez-vous les tests ?** `cryptovault_test` dédiée +
    `requireTestDatabase()` fail-fast + schéma reconstruit depuis les
    mêmes SQL ; prix stubbés.
52. **Que prouve `TradingServiceImplTest` ?** 24 scénarios : modes BUY,
    frais, soldes, TTL expiré (`advanceSeconds` simule l'horloge),
    dérive prix, rollback, concurrence (`concurrentBuysSerializeOnWalletLock`).
53. **Tests de concurrence ?** `concurrentTransfersCannotOverdraw`,
    `concurrentExecuteSameQuoteHasSingleWinner` — vrais threads sur la
    base de test.
54. **`FxmlLoadTest` ?** Charge chaque FXML user+admin → garantit qu'aucun
    `fx:id` ne manque ni qu'aucun contrôleur ne plante à l'init.
55. **Ce que les tests ne couvrent pas ?** Rendu visuel, latence API
    réelle, charge — assumé et documenté.

#### Choix de conception

56. **Pourquoi pas de microservices ?** Application desktop académique :
    un monolithe modulaire 3 couches est plus simple à maintenir et à
    défendre.
57. **Pourquoi pas d'ORM (Hibernate) ?** JDBC explicite = contrôle total
    des requêtes, verrous `FOR UPDATE` et transactions — un ORM ajouterait
    une couche opaque pour un schéma maîtrisé.
58. **Pourquoi `ConcurrentHashMap` pour les quotes ?** Registre en
    mémoire volatile : les quotes ne sont **pas** persistées (choix
    assumé — une quote expirée après restart est de toute façon invalide).
59. **Pourquoi `metadata_json` ?** Extensibilité sans migration :
    `trade_group`, `quote_id`, `usd_debit`, `realized_pl_usd` par jambe.
60. **Limites assumées ?** Simulation seule, session volatile, thin JAR,
    dépendance CoinGecko, pas de multi-devises de quote, settings
    partiellement informatifs.

### 12.D Questions difficiles (20)

1. **« Votre cost basis est faux quand on achète à plusieurs prix » ?**
   `avg_buy_price = total_invested / quantity` — la moyenne est
   **pondérée par le coût**, pas par la quantité : `repeatedBuysAccumulateCostBasis`
   le vérifie. C'est la méthode comptable standard (coût moyen).
2. **« Un SELL vend-il du FIFO ou du coût moyen ? »** Coût moyen
   proportionnel — `investedOut = qty × avgBuy` ; pas de lots FIFO (choix
   documenté).
3. **« Pourquoi le P/L réalisé est-il recalculé à l'exécution et pas à la
   quote ? »** La quote est une estimation ; entre quote et exécution un
   autre trade peut changer `avg_buy_price`. `execSell` lit la ligne
   **verrouillée** — la vérité transactionnelle.
4. **« Que se passe-t-il si deux SELL identiques sont exécutés en même
   temps ? »** Le verrou `FOR UPDATE` sur le wallet sérialise ; le second
   voit le solde déjà débité → `InsufficientFundsException` ou quantité
   réduite — jamais de solde négatif (CHECK + vérif sous verrou).
5. **« Votre lockout est contournable en changeant d'email ? »** Le
   lockout est **par compte**, pas par IP — un attaquant peut créer de
   nouveaux comptes. Limitation assumée : pas de rate-limit IP ni de
   CAPTCHA (app desktop locale).
6. **« `SessionManager` volatile = régression sécurité ? »** Trade-off
   assumé : pas de vol de token persisté ; mais pas de "se souvenir de
   moi" non plus. Pour une app desktop académique c'est cohérent ; une
   version serveur utiliserait des sessions serveur + refresh.
7. **« Votre benchmark BTC est-il honnête ? »** `alignBenchmark` apparie
    chaque snapshot au tick BTC le plus proche **dans un rayon de 24 h** ;
    au-delà il rejette plutôt que d'inventer une correspondance — limite
    documentée (peut manquer des dates si `price_history` est clairsemé).
8. **« Le stress test utilise le coût de base pour les prix manquants —
    n'est-ce pas incohérent avec la valorisation live ? »** C'est la
    **même règle** que `recordSnapshot`/`enrichWithPrices` — cohérence
    délibérée : une seule politique de valorisation dans tout le projet.
9. **« Pourquoi `returnPct` n'est-il pas un ROI sur le capital initial ? »**
   Le capital de départ n'est pas stocké ; on utilise le coût de base
   investi (ou `valeur − totalPl` comme approximation du départ). Le
   libellé UI dit explicitement « return on invested cost basis ».
10. **« Un utilisateur peut-il voir les transactions d'un autre ? »**
    Toutes les requêtes DAO filtrent `user_id = SessionManager.currentUser()`
    et les services vérifient `ownedWallet` — `*IsolatedPerUser` et
    `foreignWalletRejected`/`crossUserWalletRejected` le testent.
11. **« Que se passe-t-il si CoinGecko renvoie des prix faux ? »** Le
    système ne peut pas détecter un prix "faux" — il fait confiance à
    l'API ; la protection réelle est le TTL + dérive quote↔exécution +
    l'absence de prétention de précision.
12. **« Pourquoi ne pas chiffrer la base ? »** Hors périmètre académique ;
    la base est locale et les credentials sont externalisés — documenté
    comme limite.
13. **« `metadata_json` = injection JSON ? »** Les valeurs insérées sont
    des `BigDecimal`/UUID formatés par le code, pas de la concaténation
    utilisateur brute ; et c'est du JSON en colonne, pas du SQL dynamique.
14. **« Comment garantissez-vous l'atomicité notification + trade ? »**
    On ne le fait pas — et c'est voulu : la notification est **post-commit**
    best-effort. Exiger l'atomicité créerait un couplage qui pourrait
    faire échouer un trade déjà exécuté.
15. **« Pourquoi `UNCONSTRAINED_RESIZE_POLICY` partout ? »** Le mode
    contraint compressait les colonnes sous la largeur lisible (bug
    « BUY/SELL/SWAP = ... » corrigé en Phase 1) ; non-contraint = scroll
    horizontal prévisible.
16. **« Que se passe-t-il au redémarrage avec des quotes en mémoire ? »**
    Elles sont perdues — `ConcurrentHashMap` volatile. Cohérent : une
    quote a un TTL de 60 s, elle serait de toute façon expirée.
17. **« `price_history` n'est rempli que lors des appels `getPrices` —
    les trous de prix ? »** Exact : l'historique dépend des appels
    déclenchés par l'usage ; le benchmark gère les trous en rejetant les
    correspondances > 24 h.
18. **« Pourquoi `is_demo=1` sur toutes les transactions ? »** Marqueur
    explicite "simulation" en base — traçabilité et honnêteté du modèle ;
    un futur mode réel devrait le passer à 0.
19. **« Le thin JAR est-il acceptable pour une livraison ? »** Pour un
    projet académique oui — documenté ; un packaging jlink/JPackage est
    une perspective, pas un mensonge.
20. **« Que manque-t-il pour un vrai produit ? »** Backend multi-utilisateurs
    (aujourd'hui mono-processus), sessions persistantes, 2FA, webhooks
    prix, change audit, tests E2E UI, packaging natif — voir §12.F.

### 12.E Script de démonstration live (8–10 min)

> Identifiants : compte USER créé via l'écran Register, ADMIN via
> `AdminBootstrap` — **jamais écrits dans le projet**. Plan B CoinGecko en
> §fin.

| # | Action | Montrer | Résultat attendu | Concept prouvé |
|---|---|---|---|---|
| 1 | Lancer `mvn javafx:run` | Splash → login | Écran login Obsidian & Gold | JavaFX/FXML, thème |
| 2 | Login USER | Authentification | Arrivée sur **Home** | Session, navigation par rôle |
| 3 | Home | Stats globales + movers + top10 + carte portefeuille | Chiffres CoinGecko live + résumé | MarketService, agrégation |
| 4 | **Cryptocurrencies** | Tableau complet, recherche « sol », tri « 24h change » | Liste filtrée/triée | MarketQuery, colonnes 1h/7d |
| 5 | Clic ligne → détail | Prix, stats, description, chart, lien | Fiche coin complète | getCoinDetail, price chart |
| 6 | Bouton **Watchlist** puis page Watchlist | Ajout/retrait, quotes live | Ligne dans watchlist | Anti-doublon, FK |
| 7 | Page **My Wallets** → créer « Épargne » → transfert 500 $ | Deux wallets, SEND+RECEIVE | Soldes mis à jour des deux côtés | Transactions ACID, verrous |
| 8 | Page **Trading** → BUY 200 $ BTC → quote → execute | Frais 0,1 %, TTL, soldes | Solde USD −200, BTC +qty | Moteur deux-temps, coût de base |
| 9 | SELL 0,001 BTC → execute | Net après frais, P/L réalisé | USD crédité, tx SELL | Coût moyen, réalisé |
| 10 | SWAP BTC→ETH | Deux lignes SWAP_SELL/BUY | Solde des deux coins | Swap atomique, trade_group |
| 11 | **Portfolio Analytics** | P/L, returnPct, allocation, risque, benchmark | Indicateurs réels | Calculators purs |
| 12 | **Stress test** | −10/−30/−50 %, cash inchangé | Nouvelles valeurs + pertes | Formule, lecture seule |
| 13 | **Transactions** | Filtrer BUY/SELL/SWAP | Historique complet avec frais | Journal cohérent |
| 14 | **Notifications** | Badge, centre d'activité | Notifs des trades/transferts | Post-commit, lifecycle |
| 15 | Logout → login ADMIN | Espace admin | Dashboard, Users, Cryptos, Transactions, Audit | requireAdmin service-level |
| 16 | Suspendre le user de démo (admin) | User Management | Statut → SUSPENDED + audit | Atomicité statut+audit |
| 17 | Tentative de reconnexion user suspendu | Login refusé | « Account suspended » | Statut vérifié |
| 18 | Conclusion | Rappel simulation + architecture + tests | — | Périmètre honnête |

**Plan B (CoinGecko down)** : sauter 3–6 partiellement — les pages
montrent « stale/cached » ou « unavailable » (comportement voulu à
montrer) ; insister sur wallets/trading/analytics locaux qui restent
opérationnels ; terminer sur la sécurité et les tests.

### 12.F Implémenté vs exclu vs limites vs perspectives

**Implémenté** : toute la liste §3 + admin (§3.13) + stress test +
11 tables + 281 tests.

**Exclu volontairement** : dépôt/retrait réel, multi-devises de quote,
alertes prix watchlist (colonnes présentes, service absent), gestion des
rôles admin, gestion des prix admin, change de devise, agrégation
multi-exchanges.

**Limites connues** : simulation pure ; session volatile ; thin JAR ;
dépendance CoinGecko (rate limits, indisponibilité) ; application desktop
mono-utilisateur par processus ; `ip_address` d'audit non renseigné ;
settings partiellement informatifs ; valorisation coût de base pour les
prix manquants (choix cohérent, pas parfait).

**Perspectives** : packaging jlink/JPackage, sessions persistantes,
alertes prix réelles, export PDF/CSV, tests E2E UI (TestFX), change
devise, multi-exchanges, mode réel contrôlé — jamais présenté comme
existant.

---

## 13. Glossaire et abréviations

| Terme | Définition |
|---|---|
| **Cost basis / coût de base** | `total_invested` d'un holding = somme des USD effectivement dépensés (frais inclus à l'achat) |
| **avg_buy_price** | `total_invested ÷ quantity` — prix d'achat moyen pondéré |
| **P/L latent (unrealized)** | `valeur_actuelle − coût_de_base` sur les holdings ouverts |
| **P/L réalisé (realized)** | `proceeds_nets − coût_de_base_sorti` sur les ventes/swaps |
| **returnPct** | `totalPl ÷ baseCapital × 100` — rendement sur coût de base |
| **Quote** | Devis figé (prix, quantités, frais) valable 60 s, usage unique |
| **TTL** | Time-To-Live — durée de validité de la quote |
| **Dérive de prix** | Écart relatif entre prix de la quote et prix à l'exécution (>0,5 % → rejet) |
| **FOR UPDATE** | Verrou pessimiste SQL sur une ligne dans la transaction |
| **Stale** | Donnée marché servie depuis cache/historique au lieu de l'API live |
| **RBAC** | Role-Based Access Control — USER vs ADMIN vérifié dans les services |
| **Idempotence** | `transaction_uuid` UNIQUE — une même opération ne peut pas être dupliquée |
| **Trade group** | UUID regroupant les jambes d'un swap (SWAP_SELL + SWAP_BUY) |
| **HHI** | Herfindahl–Hirschman Index — base du score de diversification |
| **Thin JAR** | JAR sans dépendances embarquées — lancement via `mvn javafx:run` |
| **P/L** | Profit/Loss — gain/perte |
| **USD cash** | Pseudo-actif `USD` à prix fixe $1.00, `gecko_id NULL` |
| **OFL** | SIL Open Font License — licence des polices embarquées |

### Fiche révision express

- **Architecture** : FXML/controllers → services → DAO JDBC → MariaDB ;
  API CoinGecko en lecture seule.
- **Argent** : `BigDecimal`, scale 8, `HALF_UP`, jamais de `double`.
- **Trading** : quote (TTL 60 s, snapshot, usage unique) → exécution
  (verrou wallet FOR UPDATE, re-vérif solde, dérive ≤0,5 %, commit
  atomique, notification post-commit).
- **Frais** : 0,1 % (`trade.fee.rate`), scale 8.
- **Coût de base** : `total_invested`, inclut les frais à l'achat,
  réduit proportionnellement à la vente.
- **Sécurité** : BCrypt 12, lockout 5 échecs/15 min, RBAC service-level,
  prepared statements, audit, dev hooks inertes.
- **Tests** : 281, `cryptovault_test` isolée, prix stubbés.
- **Stress test** : −10/−30/−50 % sur crypto seul, USD intact, read-only.
- **Limites** : simulation, session volatile, thin JAR, CoinGecko dépendant.

