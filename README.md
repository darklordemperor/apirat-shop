# Apirat Shop

Multi-vendor marketplace portfolio monorepo (Shopee-like, simulated money) built with **Java 21**, **Spring Boot 4.2.1**, **Spring Cloud Gateway 2026.0.1**, **Keycloak 26.8.4**, **Apache Kafka 3.9.2 (KRaft)**, **PostgreSQL 18**, **Spring `JdbcClient` + Flyway**, **ArchUnit**, and **Angular 22 SSR + Tailwind CSS v4**.

See [HANDOFF.md](HANDOFF.md) for the full domain specification and [progress.md](progress.md) for phase-by-phase multi-agent progress and next tasks.

## Quick Start (Windows PowerShell)

### 1. Start Infrastructure (PostgreSQL, Kafka KRaft, Keycloak, Redis, Mailpit)
```powershell
docker compose up -d
```

- **PostgreSQL 18**: `localhost:5440` (5 isolated service DBs + `keycloak_db` via `docker/postgres/init-multi-db.sh`)
- **Kafka 3.9.2 (KRaft)**: `localhost:9094` (internal Docker network: `kafka:29092`)
- **Keycloak 26.8.4**: `http://localhost:8180` (realm `apirat-shop` auto-imported from `docker/keycloak/realm-export.json`)
- **Redis**: `localhost:6390`, holds the logins of the gateway, which does not start without it. It keeps nothing on disk: restarting it signs everybody out.

- **Object storage** (SeaweedFS, speaks S3): `localhost:8333`, holds the uploaded pictures.
- **Mailpit**: `http://localhost:8025`, the mailbox that receives every email of the system: confirming an email address, a forgotten password, news about orders, and the alerts. Nothing is really sent. Services started by hand reach it at port 1025.

Keycloak imports the realm only into an empty database. After a change to `realm-export.json`, give a running one the new settings (accounts and clients stay as they are):
```powershell
node scripts/update-realm.mjs
```

New customers confirm their email address and then choose a password of at least 8 characters. Five wrong passwords lock an account for a minute, and longer each time after that, up to 15 minutes.

Everybody can switch on a second step with an authenticator app at `/security`. Somebody who loses the phone asks an admin, who switches it off at `/admin/users`. For an admin it has to be done in the Keycloak console (http://localhost:8180): **Users → the admin → Credentials**, and delete the entry of the type `otp`.

Seeded Keycloak test accounts:
- `customer1` / `Customer123!` (`CUSTOMER`)
- `seller1` / `Seller123!` (`CUSTOMER`, `SELLER`); has no shop until they apply at `/sell` and `admin1` approves, or the demo data is loaded
- `admin1` / `Admin123!` (`CUSTOMER`, `ADMIN`)

#### Optional: demo data
After every service has started once (Flyway creates the tables), run:
```powershell
node scripts/seed-demo.mjs
```
It adds 12 accounts (15 in total), 6 shops, 48 products with 92 variants, 12 coupons, 40 checkouts (50 orders), reviews from the last two months and three chats. Running it again adds only what is missing. For longer lists, `node scripts/seed-demo.mjs --products 1000` fills the shops up to 1,000 products. `customer2`-`customer8` use the password of `customer1`, `seller2`-`seller6` that of `seller1`.

| Account | What to look at |
|---|---|
| `customer1` | 11 orders in most states, one failed refund (tried again by itself soon after the start), a filled cart |
| `customer2`, `customer3`, `customer4` | Bronze, Silver and Gold membership |
| `customer5`, `customer6` | Seller application: pending, rejected |
| `customer7`, `customer8` | Two return requests; blocked, cannot log in |
| `seller5`, `seller6` | A return to answer; one that waits for the admin |
| `seller1`, `seller2` | Shops in Apirat Mall |
| `seller3`, `seller4`, `seller5`, `seller6` | Mall application: pending, none, rejected, revoked |
| `admin1` | One seller application, one Mall application and one return to decide |

Product pictures: [scripts/product-images.md](scripts/product-images.md) lists the 48 files to create. The script connects those it finds in `frontend/public/product-images`; the frontend must be built again to serve them.

A simulated carrier moves every parcel one step further each minute (`PARCEL_STEP` of `order-service`). Orders keep moving too: after 7 days a paid order is cancelled and refunded, a shipped one is completed, and a return without an answer is accepted. Memberships of `customer2` and `customer3` end about 18 days after seeding.

### 2. Verify All Backend Modules (JUnit 5 + Testcontainers + ArchUnit)
```powershell
.\mvnw.cmd -B verify
```

### 3. Run a Backend Service Locally (with `-Xmx512m` heap cap)
```powershell
$env:JAVA_TOOL_OPTIONS="-Xmx512m"
.\mvnw.cmd spring-boot:run -pl services/user-service
.\mvnw.cmd spring-boot:run -pl services/catalog-service
.\mvnw.cmd spring-boot:run -pl services/inventory-service
.\mvnw.cmd spring-boot:run -pl services/order-service
.\mvnw.cmd spring-boot:run -pl services/mock-payment-service
.\mvnw.cmd spring-boot:run -pl services/api-gateway -Dspring-boot.run.profiles=local
```

### 4. Verify & Run Frontend (Angular 22 SSR + Tailwind v4 + Vitest)
```powershell
Set-Location .\frontend
npm.cmd test -- --watch=false
npm.cmd run build
npm.cmd start
```

End-to-end tests need the whole system with the demo data. `E2E_BASE_URL` points them to a running one, such as the Compose stack below; without it they start the dev server:
```powershell
npx.cmd playwright install --only-shell chromium firefox webkit
$env:E2E_BASE_URL = "http://localhost:4200"; npm.cmd run e2e
```
They read emails from Mailpit; `MAILPIT_URL` changes its address.

#### Two languages
The shop is in Thai at `/` and in English at `/en/`. After changing a text, bring the English file up to date and translate what it lists; otherwise the build fails:
```powershell
npm.cmd run i18n
```
`npm start` shows Thai only. For both, build and run `node dist/frontend/server/server.mjs`.

### 5. Optional: Run Full Stack in Docker Compose
```powershell
docker compose --profile app up -d --build --wait
```
The containers use the same ports as services started by hand, so stop those first. Every port is open to this machine only.

Set `PUBLIC_BASE_URL` of the frontend to the public address when the shop runs anywhere else than on http://localhost:4200: `sitemap.xml`, `robots.txt` and the previews of shared links need it.

The gateway answers 429 to whoever sends too many requests to `/api`: more than 50 per second for a user, or 100 for the address of a visitor. `RATE_LIMIT_*` changes that (`services/api-gateway/src/main/resources/application.yml`). Behind a reverse proxy, set `TRUSTED_PROXY_HOPS` of the frontend to the number of proxies, otherwise all visitors count as one.

#### Install it like an app, and messages on the phone
Browsers offer to install the shop. Under `/notifications` → **ตั้งค่าการแจ้งเตือน** everybody can switch on messages that appear while the website is closed. Both need a production build (`npm start` has no `public/sw.js` until messages are switched on) and either `localhost` or HTTPS. On an iPhone the website has to be on the home screen first.

`user-service` sends the messages, encrypted, to the push service of the browser's maker (Google, Mozilla, Apple or Microsoft), so it needs the internet. Its key is made at the first start and stays in `user_db` (`push_key`): when it is lost, everybody has to switch the messages on again.

#### Monitoring: follow one order
```powershell
$env:OBSERVABILITY_ENABLED = "true"; docker compose --profile app --profile monitoring up -d --build --wait
```
- http://localhost:3300/d/order: type an order number to see its steps, then choose a trace to see its way through all services with their log lines.
- http://localhost:9090: Prometheus with alerts. They arrive as emails in the local mailbox http://localhost:8025 (`docker/prometheus/alertmanager.yml`).

Services started by hand send their traces and logs too when `OBSERVABILITY_ENABLED` is set for them.

Events that a service could not process wait in the Admin Console under `/admin/dead-letters`.

#### Back up and restore the databases
```powershell
docker compose --profile app stop frontend api-gateway user-service catalog-service inventory-service order-service mock-payment-service keycloak
```
```powershell
node scripts/database.mjs backup
```
```powershell
node scripts/database.mjs restore backups/<time> --replace
```
A backup is a folder in `backups/` with one file per database, logins of Keycloak included, and one with the uploaded pictures. Services that run by hand must be stopped as well: a restore refuses to start while something is connected. It reads all files into new databases first, so a broken file changes nothing. Backups hold personal data and stay out of Git. Events that still wait in Kafka are not in them.

#### Look for known vulnerabilities
```powershell
node scripts/scan.mjs packages
```
```powershell
docker compose --profile app build; node scripts/scan.mjs images
```
Both fail when there is a serious one that a newer version fixes. GitHub runs them for every pull request and once a week (`security.yml`), and Dependabot proposes new versions every week. Exceptions go into `.trivyignore`.

#### Load test
With the whole system running and the demo data loaded:
```powershell
docker run --rm --add-host host.docker.internal:host-gateway -v "${PWD}:/shop:ro" grafana/k6:2.4.0 run /shop/load-test/shop.js
```
It takes about a minute: 40 visitors look around while 7 customers buy, pay by wallet and cancel again. It fails when more than 1% of the requests do, or when they get too slow (`thresholds` in `load-test/shop.js`). `-e VISITORS=100` changes the number, `-e BASE_URL=...` the address. Stock and money return, but the cancelled orders stay in the history, so do not run it against data that matters.

#### Products in a CSV file

Sellers find it under **Seller Center → หลายรายการด้วยไฟล์** (`/seller/products/csv`). The downloaded file has every column; a new one needs only `name`, `description`, `category`, `sku` and `price`:

| Column | Meaning |
|---|---|
| `product_id` | Empty for a new product. Without it, a product that already has the SKU of the first row is changed |
| `category` | Name of the category, as customers see it |
| `option1_name`, `option1_value` ... `option3_value` | For products with variants: one row per variant, with the same `name` |
| `sale_price`, `sale_starts`, `sale_ends` | Times of Thailand, such as `2027-01-31 18:00` |
| `opening_stock` | Only for new variants |

At most 2 MB and 5,000 rows. In Excel, save it as **CSV UTF-8**.

#### Test coverage

Every CI run measures how much of the code the tests reach (JaCoCo for Java, V8 for the frontend). To see it in
SonarQube Cloud, do this once:

1. In SonarQube Cloud, open the project, then **Administration → Analysis Method**, and switch **Automatic Analysis**
   off. It cannot read coverage, and a second analysis fails while it is on.
2. Create a token under **My Account → Security**.
3. In GitHub, open **Settings → Secrets and variables → Actions** and save it as the repository secret `SONAR_TOKEN`.

Without the secret the job `SonarQube Cloud with coverage` does nothing. With it, the Quality Gate also looks at the
coverage of new code, so a pull request that was green before can turn red.

To look at the numbers on this computer: `./mvnw verify` writes `target/site/jacoco/index.html` into every module, and
`npm test -- --watch=false --coverage` (in `frontend/`) prints them.

### 6. Run it on a public server
See [DEPLOY.md](DEPLOY.md). Everything is prepared, but no server exists yet.
