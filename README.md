# CryptoVault

Premium cryptocurrency portfolio & wallet management platform — Java 21, JavaFX 21, MariaDB (XAMPP), Maven.

## Requirements

| Tool    | Version | Notes                                   |
|---------|---------|-----------------------------------------|
| JDK     | 21      | Temurin / Microsoft OpenJDK             |
| Maven   | 3.9.x   | Apache Maven                            |
| MariaDB | 10.4+   | via XAMPP (`C:\xampp\mysql`)            |

## Database setup (XAMPP / phpMyAdmin)

1. Start **MySQL** in the XAMPP Control Panel (port 3306).
2. Import the schema:

   ```bash
   C:\xampp\mysql\bin\mysql.exe -u root < database\cryptovault_db.sql
   ```

   or open phpMyAdmin → Import → select `database/cryptovault_db.sql`.

3. Tables created: `users`, `wallets`, `cryptocurrencies`, `wallet_assets`,
   `transactions`, `watchlist`, `price_history`, `notifications`, `audit_logs`.

### Admin account

No default password is shipped. Create or reset an admin securely with the
bootstrap utility. The password is prompted interactively — it is never
accepted as a command-line argument and requires an interactive terminal:

```bash
java -cp target/classes;<mariadb.jar> com.cryptovault.utils.AdminBootstrap <username> <email>
```

Or via Maven (after `mvn compile`):

```bash
mvn -q compile exec:java -Dexec.mainClass="com.cryptovault.utils.AdminBootstrap" \
    -Dexec.args="admin admin@example.com"
```

The account is created/updated with role `ADMIN` and an ACTIVE status.

## Configuration

Database credentials are **not** hard-coded. Copy the example file and edit:

```
src/main/resources/db.properties.example  →  src/main/resources/db.properties
```

```properties
db.host=localhost
db.port=3306
db.name=cryptovault_db
db.user=root
db.password=
db.pool.max=10
```

`db.properties` is git-ignored — never commit real credentials.

## Local toolchain (this machine)

Portable installs live outside the repo:

- JDK 21: `C:\Users\ILIOU\tools\jdk-21.0.13.1+2`
- Maven: `C:\Users\ILIOU\tools\apache-maven-3.9.16\bin\mvn`

```bash
export JAVA_HOME="C:\\Users\\ILIOU\\tools\\jdk-21.0.13.1+2"
MVN="C:\\Users\\ILIOU\\tools\\apache-maven-3.9.16\\bin\\mvn"
$MVN clean compile
$MVN javafx:run
```

## Build & run

```bash
mvn clean compile          # compile
mvn javafx:run             # launch the application
mvn test                   # unit tests
```

### Headless DB connectivity check

```bash
mvn -q exec:java -Dexec.mainClass="com.cryptovault.MainApp" -Dexec.args="--check-db"
```

Expected output: `DB CONNECTED: MariaDB <version> — status OK`

## Project layout

```
src/main/java/com/cryptovault/
├── MainApp.java          # JavaFX entry point
├── config/               # AppConfig (externalized settings)
├── controller/           # FXML controllers (Phase 2+)
├── model/                # Domain models
├── dao/ + dao/impl/      # JDBC DAO interfaces + implementations
├── service/ + impl/      # Business logic layer
├── database/             # DatabaseManager (pooled connections)
├── security/             # BCrypt, session handling
├── api/                  # CoinGecko client
├── utils/                # Shared utilities
└── validation/           # Input validators

src/main/resources/
├── fxml/  css/  images/  icons/
└── db.properties(.example)

database/cryptovault_db.sql   # full schema + seed data
```

## Phase status

- [x] Phase 1 — Foundation (project, schema, DB layer, connectivity)
- [x] Phase 2 — Authentication (login/register, BCrypt, sessions, RBAC, lockout)
- [x] Phase 3 — UI foundation (shell, sidebar, theme, components, role-aware nav)
  - Dev screen selector: `mvn javafx:run -Dcryptovault.screen=register` (or `login`/`main`)
  - Dev auto-login for UI checks: `-Dcryptovault.devlogin=email:password` (off by default)

### Demo account (local development only)

A demo user exists for trying the UI: `demo@cryptovault.local` / `DemoPass123`.
Delete it (`DELETE FROM users WHERE username='demo'`) or change its password
before any non-local use. Admin accounts must be created via `AdminBootstrap`.
- [ ] Phase 3 — UI shell & theme
- [ ] Phase 4 — Dashboard
- [ ] Phase 5 — Crypto market (CoinGecko)
- [ ] Phase 6 — Wallets
- [ ] Phase 7 — Trading simulator
- [ ] Phase 8 — Admin dashboard
- [ ] Phase 9 — Testing & hardening
