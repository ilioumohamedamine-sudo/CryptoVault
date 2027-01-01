# CryptoVault — Script de démonstration (8–10 minutes)

> **Notes avant la présentation**
> - Les identifiants de démonstration sont **configurés localement** et ne
>   doivent **jamais** être publiés ni commités. Créez le compte USER de
>   démo via l'écran d'inscription de l'application et le compte ADMIN via
>   `AdminBootstrap` (mot de passe demandé de façon interactive).
> - Lancer : `mvn javafx:run` (MariaDB/XAMPP démarré, schéma importé).
> - Prévoir une connexion internet pour les cours CoinGecko ; en cas
>   d'indisponibilité, les données « cached/stale » restent visibles.
> - Rappel oral : CryptoVault est une **simulation** — aucun argent réel,
>   aucun exchange, aucune transaction blockchain.

---

## 0. Introduction (≈ 1 min)

- CryptoVault — « Beyond Traditional Crypto Management ».
- Plateforme desktop de gestion de portefeuille crypto **et** de trading
  **simulé** : Java 21, JavaFX, MariaDB.
- Architecture Controllers → Services → DAOs ; BigDecimal pour tous les
  montants ; thème Obsidian & Gold.
- Rappel : simulation uniquement, prix CoinGecko, frais simulés.

## 1. Connexion USER (≈ 30 s)

- Écran de login : champs email/mot de passe, mention BCrypt.
- Connexion avec le compte USER de démo → arrivée sur **Home**.

## 2. Home — vue marché (≈ 1 min)

- Stats globales : capitalisation totale, volume 24h, dominance BTC,
  variation 24h du marché.
- Top gagnants / perdants du jour (cliquables → détail coin).
- Aperçu top 10 des cryptos par capitalisation.
- Carte portefeuille : valeur totale, investi, P/L latent.
- Badge « cached/stale » si les données ne sont pas live.

## 3. Cryptocurrencies — explorateur (≈ 1 min 30)

- Page **Cryptocurrencies** : tableau rank / nom / prix / 1h / 24h / 7d /
  volume / market cap / offre en circulation.
- Recherche (« sol »), tri (market cap, prix, variations), filtre.
- Cliquer une ligne → **vue détail** : prix, variations, description,
  offre, ATH, lien officiel, graphique d'historique réel, actions
  watchlist et **Trade**.
- Cliquer **Trade** → la page Trading s'ouvre avec le coin présélectionné.

## 4. Watchlist (≈ 45 s)

- Depuis le détail coin : ajouter à la watchlist.
- Page Watchlist : quotes live, variation 24h, market cap.
- Clic sur une ligne → retour au détail coin ; bouton Remove.

## 5. Wallets (≈ 1 min)

- Page **My Wallets** : portefeuilles multiples, un par défaut.
- Ouvrir le portefeuille principal : soldes USD + cryptos,
  historique des opérations du wallet.
- **Transfert interne** : déplacer des USD vers un second portefeuille
  (créer un wallet « Épargne » si besoin), montrer le solde mis à jour
  des deux côtés.

## 6. Trading simulator (≈ 1 min 30)

- Page **Trading Simulator** : onglets BUY / SELL / SWAP.
- **BUY** : USD → BTC, montant 500, obtenir la quote (prix figé, frais
  0,1 %, TTL 60 s), exécuter → confirmation + mise à jour des soldes.
- **SELL** : vendre une fraction du BTC acheté.
- **SWAP** : échanger une partie d'un actif contre un autre.
- Montrer le journal des trades en bas de page (type, paire, quantités,
  frais, net).

## 7. Portfolio analytics + Stress Test (≈ 1 min 30)

- Page **Portfolio Analytics** : P/L latent/réalisé/total, rendement sur
  coût de base, benchmark BTC, allocation, risque (diversification,
  volatilité), historique de snapshots, objectif d'investissement.
- **Stress test** : valeur actuelle, cash USD inchangé, valeur crypto ;
  scénarios −10 % / −30 % / −50 % avec nouvelle valeur et perte estimée.
- Insister : hypothétique, lecture seule, aucune opération réelle.

## 8. Transactions & Notifications (≈ 45 s)

- **Transactions** : historique complet — les BUY/SELL/SWAP et le
  transfert interne apparaissent avec type, montants, frais, référence.
- **Notifications** : les opérations viennent d'alimenter le centre
  d'activité ; badge non lu, filtres, marquer comme lu.

## 9. Espace ADMIN (≈ 1 min)

- Déconnexion / connexion avec le compte ADMIN (créé via `AdminBootstrap`).
- **Admin Dashboard** : statistiques plateforme.
- **User Management** : liste des comptes, activer/suspendre.
- **Cryptocurrency Management** : catalogue.
- **Transaction Monitor** : ledger global, filtres.
- **Audit Logs** : journal des actions.
- Rappeler : autorisation vérifiée côté service, pas seulement dans l'UI.

## 10. Conclusion — architecture & sécurité (≈ 45 s)

- Schéma : Controllers → Services → DAOs ; SQL en `PreparedStatement`.
- Sécurité : BCrypt, sessions, RBAC, verrouillage (5 échecs), audit.
- Exactitude : BigDecimal, `HALF_UP`, atomicité des ordres (rollback).
- Limites : simulation, desktop direct-DB, dépendance CoinGecko,
  JAR thin.
- Questions / fin.

---

## Plan B (si CoinGecko indisponible)

- Les pages locales (wallets, trading avec quote si prix en cache,
  analytics sur coût de base, transactions, admin) restent démontrables ;
- Les écrans marché afficheront « stale/cached » ou « unavailable » —
  c'est un comportement prévu, à présenter comme tel.
