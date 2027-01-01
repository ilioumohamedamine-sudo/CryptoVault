# CryptoVault — Rapport de projet

**Plateforme de gestion de portefeuille et de trading de cryptomonnaies — simulation**

> **Avertissement important.** CryptoVault est une plateforme de **simulation**.
> Elle ne constitue pas une exchange, ne manipule aucun argent réel, n'effectue
> aucun dépôt, retrait ou transaction blockchain, et ne détient aucun actif
> cryptographique réel. Toutes les balances sont des montants virtuels stockés
> dans une base MariaDB locale ; tous les ordres sont simulés. Les cours
> proviennent de l'API publique CoinGecko et les frais sont des frais de
> plateforme simulés, pas des frais d'exchange réels.

---

## Table des matières

1. Introduction et contexte
2. Problématique et objectifs
3. Exigences fonctionnelles
4. Exigences non fonctionnelles
5. Architecture et choix de conception
6. Conception de la base de données
7. Authentification et autorisation
8. Intégration des données de marché
9. Gestion des portefeuilles
10. Moteur de trading simulé et calcul des frais
11. Analytics et test de stress
12. Notifications et administration
13. Stratégie de test et résultats vérifiés
14. Mesures de sécurité et limites
15. Conclusion et perspectives

---

## 1. Introduction et contexte

La généralisation des cryptomonnaies a rendu indispensable le suivi de
portefeuilles multi-actifs : cours en temps quasi réel, allocation,
performance, objectifs d'investissement. Les outils grand public existants
sont soit des exchanges réels (avec des implications réglementaires et
financières fortes), soit des simples calculateurs de portefeuille sans
moteur de négociation.

CryptoVault se positionne entre les deux : une application **desktop** de
gestion et de **simulation** de trading, permettant d'expérimenter un
parcours d'investisseur complet — exploration de marché, watchlist,
portefeuilles multiples, ordres BUY/SELL/SWAP avec frais — sans aucun risque
financier réel. Le projet s'inscrit dans le cadre d'un travail académique
visant à maîtriser une architecture logicielle complète (Java 21, JavaFX,
MariaDB) de bout en bout.

## 2. Problématique et objectifs

**Problématique.** Comment offrir une expérience de plateforme
crypto-complete — données de marché réelles, portefeuilles, ordres,
analytics — tout en garantissant qu'aucune valeur réelle ne soit engagée ?

**Objectifs.**

- Centraliser cours de marché, portefeuilles et historique des opérations.
- Simuler fidèlement un moteur d'ordres (devis → exécution) avec frais,
  validation de quote et atomicité des écritures.
- Fournir des indicateurs financiers fiables (P/L réalisé et latent,
  rendement sur coût de base, benchmark BTC, métriques de risque).
- Distinguer strictement le rôle USER de l'administration (ADMIN).
- Garantir la sécurité (hachage BCrypt, sessions, RBAC, audit).

## 3. Exigences fonctionnelles

| # | Exigence | Implémentation |
|---|----------|----------------|
| RF1 | Inscription / connexion, verrouillage | `AuthServiceImpl`, `PasswordHasher`, `SessionManager` |
| RF2 | Vue d'ensemble marché (accueil) | Page `home` : stats globales, gagnants/perdants, top 10, résumé portefeuille |
| RF3 | Explorateur de cryptomonnaies | Page `market` : recherche, filtres, tri, pagination, détail par coin |
| RF4 | Watchlist personnel | Page `watchlist` : ajout/retrait, anti-doublon, quotes live |
| RF5 | Portefeuilles multiples + transferts internes | Pages `wallets`, `dashboard` (portfolio) |
| RF6 | Simulation BUY / SELL / SWAP | Page `trading`, `TradingServiceImpl`, `TradingFeeServiceImpl` |
| RF7 | Historique des transactions | Page `transactions` |
| RF8 | Analytics + test de stress | Page `analytics`, `PortfolioAnalyticsServiceImpl` |
| RF9 | Notifications / centre d'activité | Page `notifications`, badge non lu |
| RF10 | Profil, paramètres | Pages `profile`, `settings` |
| RF11 | Administration (users, cryptos, transactions, audit) | Pages `admin/*`, `AdminServiceImpl` |

## 4. Exigences non fonctionnelles

- **Sécurité** : BCrypt, RBAC côté service, requêtes préparées, audit.
- **Exactitude financière** : `BigDecimal` partout, `HALF_UP`, aucune
  formule en `double` pour la monnaie.
- **Atomicité** : transactions SQL multi-tables pour les ordres et les
  transferts ; rollback complet en cas d'échec.
- **Résilience** : cache marché + données historiques ; fonctionnement
  hors-ligne des données locales avec étiquetage « stale ».
- **Testabilité** : base de test dédiée `cryptovault_test`, 269 tests
  JUnit 5.
- **Maintenabilité** : séparation stricte Controllers → Services → DAOs,
  configuration externalisée, aucun SQL dans les contrôleurs.

## 5. Architecture et choix de conception

### 5.1 Architecture logicielle

Trois couches strictes :

- **Controllers** (JavaFX/FXML) : interactions, présentation, appels de
  services. Aucun SQL, aucune règle métier.
- **Services** : validation, autorisation (`Authorization`), logique
  métier, gestion des transactions JDBC.
- **DAOs** : accès données via `PreparedStatement` exclusivement.

La navigation est centralisée par `NavigationService` : chaque page est un
`enum Page` portant son rôle requis ; `navigate()` recharge le FXML, injecte
le service de navigation (`Navigable`) et applique l'autorisation. Des liens
profonds à usage unique (`navigateToCoin`, `navigateToTrade`) permettent
l'enchaînement watchlist/home → détail coin → trading.

### 5.2 Choix technologiques

- **Java 21 + JavaFX 21** : UI desktop native, charts intégrés.
- **MariaDB via JDBC** : base relationnelle ACID locale ; `DatabaseManager`
  fournit un pool de connexions.
- **Gson** : parsing des réponses CoinGecko.
- **JUnit 5** : tests unitaires (calculs purs) et intégration (vraie base
  de test).
- **Thème « Obsidian & Gold »** : CSS dédié, polices Cormorant Garamond /
  Manrope embarquées (licences OFL jointes).

### 5.3 Diagramme de classes (extrait)

```mermaid
classDiagram
    class MainApp {
        +start(Stage)
        +main(String[])
    }
    class NavigationService {
        +navigate(Page)
        +navigateToCoin(String)
        +navigateToTrade(String)
    }
    class PortfolioAnalyticsServiceImpl {
        +getAnalytics()
        +recordSnapshot()
        +stressTest()
    }
    class PortfolioAnalyticsCalculator {
        +static stressTest(BigDecimal, BigDecimal) StressTestResult
        +static isCash(String) boolean
    }
    class TradingServiceImpl {
        +createQuote(TradeOrder) TradeQuote
        +execute(TradeQuote) Transaction
    }
    class AnalyticsDAO {
        +findHoldingRowsByUser(long) List~AnalyticsHoldingRow~
    }
    class StressTestResult {
        +currentValueUsd()
        +cashValueUsd()
        +cryptoValueUsd()
        +scenarios()
    }
    PortfolioAnalyticsServiceImpl --> PortfolioAnalyticsCalculator
    PortfolioAnalyticsServiceImpl --> AnalyticsDAO
    PortfolioAnalyticsServiceImpl ..> StressTestResult : returns
    TradingServiceImpl --> TradingFeeServiceImpl
    MainApp --> NavigationService
```

## 6. Conception de la base de données

Onze tables, toutes en `InnoDB` avec clés étrangères :

| Table | Rôle |
|-------|------|
| `users` | comptes, rôle USER/ADMIN, statut, échecs de connexion |
| `wallets` | portefeuilles nommés, un `is_default` par utilisateur |
| `cryptocurrencies` | catalogue (symbole, nom, `gecko_id`, actif, tri) |
| `wallet_assets` | soldes par portefeuille (`quantity`, `avg_buy_price`, `total_invested`) |
| `transactions` | ordres BUY/SELL/SWAP_*, montants, frais, statut, UUID |
| `watchlist` | suivi par utilisateur (anti-doublon par contrainte) |
| `price_history` | séries de prix persistées pour les charts |
| `notifications` | notifications par utilisateur, catégorie, lu/non lu |
| `audit_logs` | journal des actions admin/sécurité |
| `portfolio_snapshots` | instantanés de valeur (migration 008) |
| `investment_goals` | objectifs d'investissement (migration 008) |

Le seed insère le catalogue (BTC, ETH, SOL, BNB, XRP, ADA, DOGE, USDT, LINK,
DOT + `USD` comme pseudo-actif cash à prix fixe $1.00) et un compte `admin`
à hash **volontairement invalide** — aucun mot de passe par défaut n'est
livré ; l'administrateur est créé via `AdminBootstrap`.

## 7. Authentification et autorisation

- **Hachage** : BCrypt via `security/PasswordHasher`.
- **Session** : `SessionManager` conserve l'utilisateur authentifié en
  mémoire ; `Authorization.requireAuthenticated()` / `requireAdmin()` sont
  appelés dans les services — contourner l'UI n'ouvre aucun accès admin.
- **Verrouillage** : 5 échecs consécutifs (`MAX_FAILED_ATTEMPTS`) → compte
  verrouillé (`AuthServiceImpl`).
- **Statuts** : ACTIVE / SUSPENDED vérifiés à chaque login.
- **Bootstrap admin** : `AdminBootstrap` demande le mot de passe de façon
  interactive (jamais en argument CLI), hache en BCrypt, upsert le rôle
  ADMIN.
- **Audit** : actions sensibles journalisées dans `audit_logs`.

## 8. Intégration des données de marché

`CoinGeckoClientImpl` interroge `https://api.coingecko.com/api/v3` :

- `/global` — capitalisation totale, volume 24h, dominance BTC, variation
  marché 24h.
- `/coins/markets` — liste paginée avec rang, prix, variations **1h/24h/7d**,
  volume, capitalisation, offre en circulation.
- `/coins/{id}` — détail, description, site officiel, ATH, dates.
- `/coins/{id}/market_chart` — historique de prix pour les charts.
- `/simple/price` — prix groupés pour la valorisation du portefeuille.

Stratégies de résilience : cache mémoire, persistance `price_history`,
repli « stale » explicitement affiché, montants absents rendus `N/A` —
**jamais de données fabriquées**. Hors-ligne, l'application reste
utilisable pour toutes les fonctions locales ; le trading exige des quotes
fraîches et fiables.

## 9. Gestion des portefeuilles

- Portefeuilles multiples nommés, un portefeuille **par défaut** ;
  suppression encadrée (restrictions métier dans `WalletServiceImpl`).
- **Transferts internes** USD entre portefeuilles du même utilisateur,
  avec verrouillage des soldes et atomicité.
- Valorisation : prix live CoinGecko quand disponible, coût de base
  (`total_invested`) sinon — même règle pour le dashboard, l'analytics et
  le stress test.
- `USD` est un pseudo-actif (`gecko_id NULL`) traité comme cash à $1.00.

## 10. Moteur de trading simulé et calcul des frais

`TradingServiceImpl` implémente le flux **devis → exécution** :

1. `createQuote(TradeOrder)` fige prix, quantités et frais ; la quote est
   valable `trade.quote.ttl.seconds` (60 s par défaut).
2. `execute()` re-valide : solde suffisant, quote non expirée, dérive de
   prix ≤ `trade.price.tolerance` (0.5 %).
3. Frais simulés : `trade.fee.rate` = **0,1 %** par défaut
   (`TradingFeeServiceImpl`), enregistrés sur la transaction.
4. Écriture atomique : mise à jour des `wallet_assets`, insertion de la
   ligne `transactions` — rollback complet en cas d'échec.
5. Notifications et historique alimentés par la même transaction métier.

## 11. Analytics et test de stress

`PortfolioAnalyticsServiceImpl` produit : P/L latent et réalisé, rendement
(`returnPct = P/L total ÷ coût de base investi`), frais cumulés, benchmark
BTC, allocation crypto/portefeuille/catégorie, score de diversification et
volatilité (sur 30 j d'historique de prix), instantanés et objectifs.

**Test de stress** (lecture seule, `PortfolioAnalyticsCalculator.stressTest`) :

- Scénarios **−10 %, −30 %, −50 %** appliqués **uniquement aux avoirs
  crypto** ; le cash USD est inchangé. Seul le symbole `USD` est traité
  comme cash : les stablecoins (USDT, USDC…) sont classés crypto et donc
  soumis aux scénarios de baisse (comportement vérifié par test).
- Formule par scénario de baisse `s` :
  `V = V_USD + V_crypto × (1 − s/100)` ; `Perte = V_actuel − V`.
- Calculs en `BigDecimal` (échelle 8, `HALF_UP`) ; données réelles
  (prix live ou coût de base) ; **aucune écriture** en base — vérifié par
  test (`stressTestIsReadOnly`).

## 12. Notifications et administration

- **Notifications** : générées par les workflows réels (trade exécuté,
  transferts, événements de sécurité) ; centre d'activité avec catégories,
  filtres lu/non lu, recherche, pagination, badge non lu synchronisé.
- **Administration** : dashboard plateforme, gestion des utilisateurs
  (activation/suspension), catalogue crypto, moniteur de transactions
  (filtres type/utilisateur/dates, pagination), journal d'audit. Toutes les
  opérations passent par `requireAdmin()` côté service.

## 13. Stratégie de test et résultats vérifiés

- **269 tests JUnit 5 — 0 échec, 0 erreur, 0 ignoré** (`mvn clean test`,
  dernier run vérifié).
- Tests unitaires purs : calculateurs (`PortfolioCalculatorTest`,
  `PortfolioAnalyticsCalculatorTest`), tri/recherche marché (`MarketQueryTest`),
  hasher, validation.
- Tests d'intégration : base **`cryptovault_test` dédiée** (jamais la base
  de développement), `TestDatabase.ensureReady()` prépare le schéma ;
  prix CoinGecko stubbés — aucune donnée de marché fabriquée en base.
- Couverts : verrouillage login, inscriptions, portefeuilles/transferts,
  BUY/SELL/SWAP (frais, TTL quote, dérive de prix, rollback), analytics,
  stress test (3 scénarios, cash-only, vide, read-only), notifications,
  admin (autorisation, users, transactions, audit).
- `FxmlLoadTest` charge tous les FXML ; `TestDatabaseGuardTest` protège
  l'isolation de la base de test.

## 14. Mesures de sécurité et limites

**Mesures** : BCrypt, sessions, RBAC service-level, requêtes préparées,
verrouillage, audit, pas de secret dans le code ni le dépôt
(`db.properties` git-ignoré, exemple avec placeholders uniquement), hooks
de dev inertes par défaut.

**Limites assumées** :

- Simulation uniquement — aucune valeur réelle.
- Application desktop connectée **directement** à la base : à n'exposer
  que sur une machine de confiance.
- Dépendance à CoinGecko (quota public, indisponibilité → cache/stale).
- JAR « thin » : les dépendances ne sont pas embarquées ; lancement via
  `mvn javafx:run` ou classpath complet.
- Certaines préférences de l'écran Settings sont indicatives (non
  configurables) — limitation documentée, pas un stub caché.

## 15. Conclusion et perspectives

CryptoVault démontre une chaîne complète : UI JavaFX soignée (thème Obsidian
& Gold), couche service à règles strictes, persistance ACID, intégration
données de marché réelle avec résilience hors-ligne, moteur de trading
simulé sûr (quotes, frais, atomicité) et analytics financières traçables —
le tout vérifié par 269 tests automatisés sur une base isolée.

Perspectives : packaging autonome (jlink/JPackage), notifications push,
export de rapports, multi-devises de quote, et éventuelle exposition
réseau contrôlée — toujours dans le cadre d'une simulation.
