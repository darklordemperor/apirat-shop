# Apirat Shop

Multi-vendor marketplace portfolio monorepo (Shopee-like, simulated money) built with **Java 21**, **Spring Boot 4.2.1**, **Spring Cloud Gateway 2026.0.1**, **Keycloak 26.8.4**, **Apache Kafka 3.9.2 (KRaft)**, **PostgreSQL 18**, **Spring `JdbcClient` + Flyway**, **ArchUnit**, and **Angular 22 SSR + Tailwind CSS v4**.

See [HANDOFF.md](HANDOFF.md) for the full domain specification and [progress.md](progress.md) for phase-by-phase multi-agent progress and next tasks.

A buyer can pay once for items from several shops. Each seller ships independently, and a refund for one order must leave the others intact. This repository demonstrates that workflow with simulated money.

[Follow a purchase](docs/concepts.md) · [Learning guides](#learning-guides) · [Local setup](#quick-start-windows-powershell) · [Deployment](DEPLOY.md)

## How the shop fits together

[![Browser, Angular web server, gateway, identity, five service databases and Kafka](docs/architecture/system-overview.svg)](docs/architecture/system-overview.svg)

| Question | Start here |
| --- | --- |
| What runs where, and on which port? | [Infrastructure](docs/architecture/infrastructure.svg): the containers, optional profiles and the development, HA and production setups |
| Why did my cart change after a failed payment? | [Checkout decisions](docs/concepts.md#one-payment-across-two-shops) and [message sequence](docs/architecture/checkout-sequence.svg) |
| What can a seller do after shipping? | [Delivery and returns](docs/concepts.md#delivery-and-returns) |
| Where does a request become a database write? | [Angular flow](docs/architecture/frontend-architecture.svg), [service layers](docs/architecture/backend-architecture.svg) and [purchase relationships](docs/architecture/database-erd.svg) |
| How can I investigate a stuck order? | [Operator walkthrough](docs/concepts.md#investigate-a-stalled-purchase) and [monitoring configuration](docker/prometheus) |

The [frontend](frontend/README.md) renders public product pages and calls the [gateway](services/api-gateway) on the web origin. Each [domain service](services) owns its SQL migrations. [Service support](service-support) provides shared technical adapters, [shared contracts](shared-contracts) defines messages and [log export](log-export) connects logs to the optional monitoring stack. See the [root build](pom.xml) and [CI checks](.github/workflows/ci.yml).

**API references** · [User](openapi/user-service.json) · [Catalog](openapi/catalog-service.json) · [Inventory](openapi/inventory-service.json) · [Order](openapi/order-service.json) · [Mock payment](openapi/mock-payment-service.json) · [Internal HTTP examples](shared-contracts/src/test/resources/contracts/http) · [Current events](shared-contracts/src/test/resources/contracts/events) · [Earlier events](shared-contracts/src/test/resources/contracts/events-old)

## Learning guides

| Area | Guides in reading order |
| --- | --- |
| Boundaries and access | [Service layers](docs/concepts/service-layers.md) · [Internal HTTP](docs/concepts/internal-http.md) · [Wiring](docs/concepts/wiring.md) · [Routing](docs/concepts/routing.md) · [Sessions](docs/concepts/sessions.md) · [CSRF](docs/concepts/csrf.md) · [Login keys](docs/concepts/login-keys.md) · [Account recovery](docs/concepts/account-recovery.md) · [Seller approval](docs/concepts/seller-approval.md) · [Staff](docs/concepts/staff.md) · [Moderation](docs/concepts/moderation.md) · [Account deletion](docs/concepts/account-deletion.md) · [Rate limits](docs/concepts/request-limits.md) |
| Storefront and catalog | [Rendering](docs/concepts/rendering.md) · [Page cache](docs/concepts/page-cache.md) · [Browser session](docs/concepts/browser-session.md) · [Browser policy](docs/concepts/browser-policy.md) · [Localization](docs/concepts/localization.md) · [Accessible grid](docs/concepts/accessible-grid.md) · [Search input](docs/concepts/search-input.md) · [Catalog query](docs/concepts/catalog-query.md) · [Count cache](docs/concepts/count-cache.md) · [Popular terms](docs/concepts/popular-terms.md) · [Comparison](docs/concepts/comparison.md) · [Recommendations](docs/concepts/recommendations.md) · [Saved interests](docs/concepts/saved-interests.md) · [Variants](docs/concepts/variants.md) · [Product versions](docs/concepts/product-versions.md) · [Categories](docs/concepts/categories.md) · [CSV import](docs/concepts/catalog-import.md) · [Picture storage](docs/concepts/picture-storage.md) · [Reviews](docs/concepts/reviews.md) · [Questions](docs/concepts/questions.md) · [Content reports](docs/concepts/content-reports.md) · [Chat](docs/concepts/chat.md) |
| Cart and pricing | [Cart](docs/concepts/cart.md) · [Preview](docs/concepts/preview.md) · [Address](docs/concepts/address.md) · [Repricing](docs/concepts/repricing.md) · [Bundles](docs/concepts/bundles.md) · [Shipping](docs/concepts/shipping.md) · [Preorders](docs/concepts/preorders.md) · [Coupons](docs/concepts/coupons.md) · [Coupon limits](docs/concepts/coupon-limits.md) · [Flash sales](docs/concepts/flash-sales.md) · [Points](docs/concepts/points.md) |
| Order and payment | [Idempotency](docs/concepts/idempotency.md) · [Checkout saga](docs/concepts/saga.md) · [Stock locks](docs/concepts/stock-locks.md) · [Stock history](docs/concepts/stock-history.md) · [Payment page](docs/concepts/payment-page.md) · [Cash on delivery](docs/concepts/cash-on-delivery.md) · [Mock charge](docs/concepts/mock-charge.md) · [Expiry](docs/concepts/expiry.md) · [Wallet](docs/concepts/wallet.md) · [Shipment race](docs/concepts/shipment-race.md) · [Compensation](docs/concepts/compensation.md) · [Order clocks](docs/concepts/order-clocks.md) · [Parcels](docs/concepts/parcels.md) · [Returns](docs/concepts/returns.md) · [Refunds](docs/concepts/refunds.md) · [Settlement](docs/concepts/settlement.md) · [Tax invoices](docs/concepts/tax-invoices.md) · [Sales](docs/concepts/sales.md) · [Membership](docs/concepts/membership.md) · [Renewal](docs/concepts/renewal.md) |
| Persistence and events | [Schema history](docs/concepts/schema-history.md) · [Snapshots](docs/concepts/snapshots.md) · [Order pages](docs/concepts/order-pages.md) · [Transactions](docs/concepts/transactions.md) · [Outbox](docs/concepts/outbox.md) · [Deduplication](docs/concepts/deduplication.md) · [Retention](docs/concepts/retention.md) · [Dead letters](docs/concepts/dead-letters.md) · [Event contracts](docs/concepts/event-contracts.md) · [Nightly reconciliation](docs/concepts/books.md) |
| Delivery and diagnosis | [Live updates](docs/concepts/live-updates.md) · [Notification inbox](docs/concepts/inbox.md) · [Order email](docs/concepts/order-email.md) · [Web Push](docs/concepts/web-push.md) · [Errors](docs/concepts/errors.md) · [Circuit breakers](docs/concepts/circuit-breakers.md) · [Tracing](docs/concepts/tracing.md) · [Browser health](docs/concepts/browser-health.md) · [Service goals](docs/concepts/service-goals.md) · [Incident triage](docs/concepts/incident-triage.md) |
| Build and operations | [API contracts](docs/concepts/api-contracts.md) · [Test strategy](docs/concepts/test-strategy.md) · [Mutation tests](docs/concepts/mutation-tests.md) · [CI and delivery](docs/concepts/pipeline.md) · [Scanning](docs/concepts/scanning.md) · [Load tests](docs/concepts/load-tests.md) · [Containers](docs/concepts/containers.md) · [Public edge](docs/concepts/public-edge.md) · [Rolling updates](docs/concepts/rolling-updates.md) · [High availability](docs/concepts/high-availability.md) · [Backup](docs/concepts/backup.md) |

## Quick Start (Windows PowerShell)

Start at the repository root with Docker Desktop using Linux containers and Compose v2. Host builds use JDK 21 and Node.js 24 with npm. Use the checked-in Maven wrapper. Run `npm.cmd --prefix frontend ci` on a fresh checkout before host frontend commands. Use a disposable development environment with the listed ports free.

**Shortest route to the storefront** · Run `docker compose --profile app up -d --build --wait` and open [localhost:4200](http://localhost:4200). This starts the infrastructure too. For host development use steps 1–4 instead. Return to the root before step 5. Use separate terminals for long-running services.

| Scope | Setting | Effective behavior |
| --- | --- | --- |
| Host | [Environment example](.env.example), [Compose](compose.yaml) | Compose interpolates host variables and local environment files. A separately launched JVM reads its own environment and application settings. Match port overrides on both sides. |
| Gateway | `SPRING_PROFILES_ACTIVE` | Host HTTP needs `local`. Development Compose selects `local,docker`. Secure cookies are the base default. |
| Services | `DB_URL`, `DB_PASSWORD`, `KEYCLOAK_ISSUER_URI` | Host defaults use local infrastructure. Compose supplies service DNS and database-specific credentials. Keep real values outside Git. |
| Optional tools | `OBSERVABILITY_ENABLED`, profiles `monitoring`, `alerts`, `backup` | Enable telemetry export and the monitoring processes together. `alerts` is the part of `monitoring` that sends emails. Backups have a separate schedule. |
| Production | `SHOP_HOST`, `LOGIN_HOST`, `SMTP_HOST`, service credentials | [Production overlay](compose.production.yaml) requires environment values. Follow [deployment setup](DEPLOY.md) only for an authorized server. |

**If startup fails**, use `docker compose --profile app ps` to check dependency health. For a login loop compare the issuer and web origin, then check Redis. For a missing product verify catalog visibility and inventory event delivery. See [operational limits](docs/concepts.md#review-boundaries).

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

Everybody can switch on a second step with an authenticator app at `/security`. Admins need one: without it the pages under `/admin` stay closed, and changes there need a login of the last 30 minutes. Somebody who loses the phone asks an admin, who switches it off at `/admin/users`. For an admin it has to be done in the Keycloak console (http://localhost:8180): **Users → the admin → Credentials**, and delete the entry of the type `otp`.

On the same page they can add a passkey: the fingerprint, the face or the PIN of the device then works instead of the password and the code. The password stays. Passkeys belong to the host name of Keycloak, so they stop working when that changes. A Keycloak that was started before 2026-12-24 gets them with `node scripts/update-realm.mjs`.

`admin1` has an authenticator app already. For the code, add the key `MFYGS4TBOQWWIZLWMVWG64DNMVXHILJR` to your own app by hand (6 digits, every 30 seconds). It is public, so it is only for local use. A Keycloak that was started before 2026-12-26 does not know it: run `node scripts/update-realm.mjs`, log in as `admin1` with the password alone and add an app of your own at `/security`.

Seeded local accounts are defined in the [development realm](docker/keycloak/realm-export.json). The customer, seller and administrator fixtures are for disposable demos. A seller role alone does not create a shop. Apply at `/sell` and obtain approval or use the demo data.

#### Optional: demo data
After every service has started once (Flyway creates the tables), run:
```powershell
node scripts/seed-demo.mjs
```
It adds 12 accounts (15 in total), 6 shops, 48 products with 92 variants, 12 coupons, 40 checkouts (50 orders), reviews from the last two months and three chats. Running it again adds only what is missing. For longer lists, `node scripts/seed-demo.mjs --products 1000` fills the shops up to 1,000 products.

| Account | What to look at |
|---|---|
| `customer1` | 11 orders in most states, one failed refund (tried again by itself soon after the start), a filled cart |
| `customer2`, `customer3`, `customer4` | Bronze, Silver and Gold membership |
| `customer5`, `customer6` | Seller application: pending, rejected |
| `customer7`, `customer8` | Two return requests; blocked, cannot log in |
| `seller5`, `seller6` | A return to answer; one that waits for the admin |
| `seller1`, `seller2` | Shops in Apirat Mall, with featured products, groups and saved answers for the chat; `customer1` bought a gift from both |
| `seller3`, `seller4`, `seller5`, `seller6` | Mall application: pending, none, rejected, revoked |
| `admin1` | The overview; one seller application, one Mall application and one return to decide |

Product pictures: [scripts/product-images.md](scripts/product-images.md) lists the 48 files to create. The script connects those it finds in `frontend/public/product-images`; the frontend must be built again to serve them.

A simulated carrier moves every parcel one step further each minute (`PARCEL_STEP` of `order-service`). Orders keep moving too: after 7 days from payment or the later pre-order dispatch date, an unshipped paid order is cancelled and refunded, a shipped one is completed, and a return without an answer is accepted. Memberships of `customer2` and `customer3` end about 18 days after seeding.

### 2. Verify All Backend Modules (JUnit 5 + Testcontainers + ArchUnit)
```powershell
.\mvnw.cmd -B verify
```

The format of the Java code is Palantir's, and Checkstyle looks for a few more things. The first command repairs the format, the second one only reports. CI fails when one of them finds something:
```powershell
.\mvnw.cmd spotless:apply
```
```powershell
.\mvnw.cmd checkstyle:check
```

After a service response changes, regenerate its description and then the website types. The order-service example below updates files. For a read-only comparison use the ordinary verification and build commands above and below.
```powershell
.\mvnw.cmd -B test -pl services/order-service -am "-Dtest=ApiDescriptionTest" "-Dopenapi.update=true" "-Dsurefire.failIfNoSpecifiedTests=false"
```
```powershell
npm.cmd --prefix frontend run api-types
```

Do the tests of the code about money notice a mistake? This changes the code in small ways and fails when they notice fewer than 90% of the changes. It takes no Docker, and the report is in `target/pit-reports`:
```powershell
.\mvnw.cmd -Pmutation -pl "services/order-service,services/user-service" -am test-compile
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
`npm.cmd run lint` looks for mistakes and for things a keyboard or a screen reader cannot use (ESLint), and `npm.cmd run format` arranges the code (Prettier). CI fails when one of them would find something.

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

`WEB_PROCESSES` is the number of processes that render pages (2; each uses up to one core and 150 to 500 MB). They keep a page that is the same for everybody for `PAGE_CACHE_SECONDS` (5).

The gateway answers 429 to whoever sends too many requests to `/api`: more than 50 per second for a user, or 100 for the address of a visitor. `RATE_LIMIT_*` changes that (`services/api-gateway/src/main/resources/application.yml`). Behind a reverse proxy, set `TRUSTED_PROXY_HOPS` of the frontend to the number of proxies, otherwise all visitors count as one.

#### Install it like an app, and messages on the phone
Browsers offer to install the shop. Under `/notifications` → **ตั้งค่าการแจ้งเตือน** everybody can switch on messages that appear while the website is closed. Both need a production build (`npm start` has no `public/sw.js` until messages are switched on) and either `localhost` or HTTPS. On an iPhone the website has to be on the home screen first.

`user-service` sends the messages, encrypted, to the push service of the browser's maker (Google, Mozilla, Apple or Microsoft), so it needs the internet. Its key is made at the first start and stays in `user_db` (`push_key`): when it is lost, everybody has to switch the messages on again.

#### Monitoring: health, and the way of one order
```powershell
$env:OBSERVABILITY_ENABLED = "true"; docker compose --profile app --profile monitoring up -d --build --wait
```
- http://localhost:3300/d/health: whether everything works, how fast it is, which queries take the most time, how far each service is behind with its events, the age of the last backup, and what the browsers of customers report: how fast pages feel (LCP, INP, CLS) and errors in the page. The browser sends no name and no address of a customer.
- http://localhost:3300/d/goals: what the shop promises, and how much of the allowed errors is left (see *Goals* below).
- http://localhost:3300/d/order: type an order number to see its steps, then choose a trace to see its way through all services with their log lines.
- http://localhost:3300/explore: search in all logs (Loki) and traces (Jaeger). A log line has a button to its trace, and each step of a trace one to its log lines. Alloy brings the output of what is not written in Java, such as PostgreSQL, Keycloak and the website, and leaves out lines that look like they contain a secret. Logs stay for a week, traces until the container is removed.
- http://localhost:9090: Prometheus with alerts. They arrive as emails in the local mailbox http://localhost:8025 (`docker/prometheus/alertmanager.yml`). On a public server they are really sent ([DEPLOY.md](DEPLOY.md#hear-about-problems)). The profile `alerts` starts only this part, without the dashboards, traces and logs. The [runbook](docs/runbook.md) says what to do about each one. The rules in `docker/prometheus/alerts.yml` and `slo.yml` have tests, which CI runs as well:
  ```powershell
  docker run --rm -v "${PWD}/docker/prometheus:/rules:ro" --entrypoint promtool prom/prometheus:v3.2.1 test rules /rules/alerts.test.yml /rules/slo.test.yml
  ```

##### Goals
| Goal | Promise, over 30 days |
|---|---|
| `requests` | 99.9% of the requests to `/api` are answered without an error of the shop |
| `speed` | 95% of them within 500 ms |
| `checkouts` | 99.5% of the checkouts can be paid within 5 seconds. Sold out is an answer too |

An email comes when the share that may go wrong is being used up too fast, not for every single error. To change a goal, change its `slo:budget` in `docker/prometheus/slo.yml`. Prometheus keeps its numbers for 35 days, at most 5 GB.

Services started by hand send their traces and logs too when `OBSERVABILITY_ENABLED` is set for them.

Events that a service could not process wait in the Admin Console under `/admin/dead-letters`.

Every night at 03:30 (`BOOKS_CRON`) `order-service` sends what every finished checkout should have cost and used, and `mock-payment-service` and `inventory-service` compare it with the money and the stock they moved. What differs waits under `/admin/books`, and an alert comes. Nothing is corrected by itself.

An error in a browser arrives with the file and line of the source. The source maps for that stay on the server and are never sent to a browser.

#### Back up and restore the databases
The shop can go on during a backup. This one goes to `backups/<time>`:
```powershell
node scripts/database.mjs backup
```
With the profile `backup` there is one every night at `BACKUP_AT` (03:00) in `backups/auto`, and the newest `BACKUP_KEEP` (14) stay. After a night when the computer was off, it is made up for at the start. An alert says when one failed or is too old:
```powershell
docker compose --profile app --profile backup up -d --build --wait
```
Before a restore everything has to stop, services that run by hand too. It refuses to start while something is connected:
```powershell
docker compose --profile app stop frontend api-gateway user-service catalog-service inventory-service order-service mock-payment-service keycloak
```
```powershell
node scripts/database.mjs restore backups/<time> --replace
```
A backup is a folder with one file per database, logins of Keycloak included, and one with the uploaded pictures. It only counts when every file could be read into an empty database. A restore reads all files into new databases first, so a broken file changes nothing, and sends the events of the last ten minutes again: the databases are saved within the same second, but not at the same moment. Backups hold personal data and stay out of Git. They are on the same disk as the shop, so copy them to another place.

A public server can also go back to any moment of the last week: see [DEPLOY.md](DEPLOY.md#go-back-to-a-moment).

#### Update while customers go on shopping
With everything twice (below), or on the server:
```powershell
$env:COMPOSE_FILE = "compose.yaml;compose.ha.yaml"; docker compose --profile app build; node scripts/update.mjs
```
Every service gets its new container first, and an old one stops only when the new one is healthy. When it does not become healthy, the old ones stay and the command fails. A service needs its memory twice for about half a minute. It does not work for the plain development setup, where every container has a fixed name and port. The first start with new settings for PostgreSQL still interrupts the shop, so do that at a quiet time.

#### Run everything twice
```powershell
docker compose -f compose.yaml -f compose.ha.yaml --profile app up -d --build --wait
```
The development overlay requests two application instances and two Keycloak instances, Redis with Sentinel, a PostgreSQL standby and three Kafka brokers. Storage remains a single service. Earlier local experiments estimated about 4 GB additional memory and a short Redis interruption. A hung process and an interrupted request can still cause errors.

A login interrupted by Keycloak failover may need to restart. Kafka is configured for three replicas and two in-sync copies for fully acknowledged writes. Losing quorum can delay payment readiness. Switching between broker layouts does not migrate event history.

The HA overlay uses [Patroni](docker/postgres/patroni.yml) with synchronous mode. The primary can continue alone when a standby is missing. Earlier local experiments reported a 20–30 second interruption during failover. This is a historical observation. Both instances share one machine and still need independent backups. To inspect the leader, run
```powershell
docker compose -f compose.yaml -f compose.ha.yaml exec postgres patronictl list
```
The data stays when you change between one and two of everything. Before going back to one, `postgres` has to be the main one again:
```powershell
docker compose -f compose.yaml -f compose.ha.yaml exec postgres patronictl switchover apirat-shop --leader postgres-standby --candidate postgres --force
```
```powershell
docker compose --profile app up -d --wait --remove-orphans
```

#### Look for known vulnerabilities and secrets
```powershell
node scripts/scan.mjs secrets
```
```powershell
node scripts/scan.mjs packages
```
```powershell
docker compose --profile app build; node scripts/scan.mjs images
```
The first one fails when a file that Git would hold contains a key or a token, the others when there is a serious vulnerability that a newer version fixes. GitHub runs them for every pull request and once a week (`security.yml`), and Dependabot proposes new versions every week. Exceptions go into `.trivyignore`.

After the browser tests CI also lets ZAP visit the website and look at headers and cookies. To do the same with a running shop:
```powershell
docker run --rm --network container:apirat-shop-frontend -v "${PWD}/docker/zap:/zap/wrk:ro" zaproxy/zap-stable:2.17.1 zap-baseline.py -t http://localhost:4200 -c rules.tsv -m 2
```
What it may find is in `docker/zap/rules.tsv`.

#### Load test
Use only an isolated full stack seeded with disposable demo data. The measurements below are historical.
```powershell
docker run --rm --add-host host.docker.internal:host-gateway -v "${PWD}:/shop:ro" grafana/k6:2.4.0 run /shop/load-test/shop.js
```
It takes about a minute: 40 visitors look around while 7 customers buy, pay by wallet and cancel again. It fails when more than 1% of the requests do, or when they get too slow (`thresholds` in `load-test/shop.js`). `-e VISITORS=100` changes the number, `-e BASE_URL=...` the address. Stock and money return, but the cancelled orders stay in the history, so do not run it against data that matters.

`limit.js` finds out how much the shop can take: the load rises step by step. Start the gateway with higher limits first:
```powershell
$env:RATE_LIMIT_VISITOR_PER_SECOND = "100000"; $env:RATE_LIMIT_VISITOR_BURST = "100000"; $env:RATE_LIMIT_USER_PER_SECOND = "100000"; $env:RATE_LIMIT_USER_BURST = "100000"; docker compose --profile app up -d --wait api-gateway
```
```powershell
docker run --rm --add-host host.docker.internal:host-gateway -v "${PWD}:/shop:ro" grafana/k6:2.4.0 run -e KIND=pages /shop/load-test/limit.js
```
`KIND` is `pages`, `api` or `orders` (customers who buy at the same time). On the development computer (i5-12400F, everything on it, other projects running), 95% of the answers came within:

| Load | Time |
|---|---|
| 400 pages per second | 52 ms |
| 800 API requests per second, 480 products | 27 ms |
| 800 API requests per second, 50,000 products | 51 ms |
| 56 customers buying at once, until they can pay | 0.63 s |

#### Products in a CSV file

Sellers find it under **Seller Center → หลายรายการด้วยไฟล์** (`/seller/products/csv`). The downloaded file has every column; a new one needs only `name`, `description`, `category`, `sku` and `price`:

| Column | Meaning |
|---|---|
| `product_id` | Empty for a new product. Without it, a product that already has the SKU of the first row is changed |
| `category` | Name of the category, as customers see it. A subcategory is `Main > Sub`; its name alone is enough when no other category has it |
| `option1_name`, `option1_value` ... `option3_value` | For products with variants: one row per variant, with the same `name` |
| `sale_price`, `sale_starts`, `sale_ends` | Times of Thailand, such as `2027-01-31 18:00` |
| `opening_stock` | Only for new variants |
| `preorder_ships_on` | For a pre-order: the day from which it is sent, such as `2027-01-31`. Empty for goods that are there |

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
