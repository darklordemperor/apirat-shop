# Apirat Shop — Multi-Agent Progress Tracker

Last updated: `2026-12-26` (Phase 9 hardening by **Claude Code**)

> **For Next Agent (`Claude Code` / `Codex` / `Antigravity`)**:
> 1. Read [HANDOFF.md](HANDOFF.md) first for all domain rules and **Confirmed `(proposed)` Decisions**.
> 2. Respect Clean Architecture (`domain` <- `application` <- `infrastructure` & `presentation`) inside every domain service — `CleanArchitectureTest` (`ArchUnit`) runs automatically on `.\mvnw.cmd verify`.
> 3. Use Spring `JdbcClient` + Flyway SQL migrations only (**no JPA/Hibernate**).
> 4. Keep `mvnw` and `*.sh` strictly `LF` line endings (enforced by `.gitattributes` and CI).
> 5. Update this `progress.md` file when finishing your assigned phase.

---

## Roadmap Status

| Phase | Scope | Status | Owner / Notes |
|---:|---|---|---|
| **1** | Skeleton, Docker Compose, API Gateway (BFF), Keycloak, Roles, CI | **DONE** | Completed & verified `2026-12-22` |
| **2** | Seller application, admin seller approval, catalog with option groups & variants | **DONE** | Completed & verified `2026-12-22` |
| **3** | Inventory per variant & reservations, multi-shop cart, checkout saga, mock payment | **DONE** | Completed & verified `2026-12-22` |
| **4** | Order lifecycle (`PENDING_STOCK`..`COMPLETED`/`CANCELLED`), auto-cancel/expiry/complete (`Clock`), per-order refund | **DONE** | Completed & verified `2026-12-22` |
| **5** | Coupons (`PLATFORM`/`SHOP`, `PRODUCT`/`SHIPPING`, `scope`: `ALL`/`SHOP`/`MALL`, proportional allocation, preview endpoint) | **DONE** | Completed & verified `2026-12-22` |
| **6** | Subscription (`BRONZE`/`SILVER`/`GOLD`, monthly/annual, immediate prorated upgrade, next-term downgrade, monthly tier coupon quota) | **DONE** | Completed & verified `2026-12-22` |
| **7** | Apirat Mall (shop application, admin approval, `Mall` badge, `MALL` scope coupons) | **DONE** | Completed & verified `2026-12-22` |
| **9** | Refactor and hardening: listing speed, pictures, shared module, monitoring, dead letters, full Docker stack, end-to-end tests | **DONE** | Completed & verified `2026-12-22` |

---

## Confirmed Decisions Log (`2026-12-22`)

1. **Project & Package Naming**: Directory `C:\projects\apirat-shop`, Maven group/package `com.apirat.shop`, Keycloak realm `apirat-shop`.
2. **Persistence**: Spring `JdbcClient` + Flyway migrations across all 5 domain services (`no JPA`).
3. **Clean Architecture + ArchUnit**: Enforced in `user-service`, `catalog-service`, `inventory-service`, `order-service`, and `mock-payment-service` (`domain` has zero Spring/Jakarta/outer-layer imports; `application` has zero Spring/infrastructure/presentation imports). `api-gateway` is BFF/routing only.
4. **Gateway Stack & BFF Session**: `spring-cloud-starter-gateway-server-webflux` (`Spring Cloud 2026.0.1` / `Spring Boot 4.2.1`) with OIDC Authorization Code + PKCE (`S256`), `APIRAT_SESSION` cookie (`HttpOnly`, `SameSite=Lax`, `Secure=true` default / `Secure=false` under `local` profile), `XSRF-TOKEN` / `X-XSRF-TOKEN` CSRF protection, `TokenRelay`, and `X-Request-Id` propagation.
5. **Blocked User & Seller Visibility**: Admin block disables user login + `user-service` rejects blocked accounts (`403 ProblemDetail`) and emits `user.blocked.v1` (`UserBlockedEvent` in `shared-contracts`) so `catalog-service` hides that seller's products locally.
6. **Timeouts, Coupon Fallback & Subscription Rules**:
   - `PENDING_PAYMENT` expires after 15m and releases stock; `PAID` unchanged for 7d auto-cancels & refunds; `SHIPPED` unchanged for 7d becomes `COMPLETED` (all driven by injected `java.time.Clock`).
   - Invalidated `SHOP` coupon is removed and replaced by best eligible `PLATFORM` coupon with removal reason in `POST /api/v1/checkout/preview`.
   - Subscription upgrade applies immediately (prorated); downgrade applies next term.

---

## Phase 1 Deliverables Completed

### 1. Monorepo & Build Tooling
- Root aggregator [pom.xml](pom.xml) (`Spring Boot 4.2.1`, `Spring Cloud 2026.0.1`, `springdoc-openapi 3.3.0`, `ArchUnit 1.5.1`, Surefire `-Xmx512m`).
- Maven Wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties` -> Maven `3.10.2`) + [.gitattributes](.gitattributes) (`eol=lf` on `mvnw` and `*.sh`).
- `shared-contracts` module (pure Java records/enums/constants, zero business logic):
  - `HttpHeaderNames` (`X-Request-Id`, `Idempotency-Key`)
  - `ShopRole` (`CUSTOMER`, `SELLER`, `ADMIN`)
  - `AuthSessionResponse`, `UserProfileDto`
  - `EventEnvelope<T>`, `UserBlockedEvent`, `SellerApprovedEvent`

### 2. Docker Compose, Isolated Databases & Keycloak
- [compose.yaml](compose.yaml) with non-conflicting host ports (safe alongside `digital-wallet`):
  - `postgres:18-alpine` -> host `5440:5432`, runs [docker/postgres/init-multi-db.sh](docker/postgres/init-multi-db.sh) creating 6 isolated DBs + roles (`keycloak_db`/`keycloak_svc`, `user_db`/`user_svc`, `catalog_db`/`catalog_svc`, `inventory_db`/`inventory_svc`, `order_db`/`order_svc`, `payment_db`/`payment_svc`) with `PUBLIC` access revoked.
  - `apache/kafka:3.9.2` (KRaft mode) -> host `9094:9094`, internal `kafka:29092`.
  - `quay.io/keycloak/keycloak:26.8.4` -> host `8180:8080`, imports [docker/keycloak/realm-export.json](docker/keycloak/realm-export.json) (`CUSTOMER` default role on registration, `SELLER`, `ADMIN`, confidential PKCE client `apirat-gateway`, realm role mapper into ID & access tokens, seeded users `customer1`, `seller1`, `admin1`).
  - Optional `app` profile (`docker compose --profile app up -d --build`) using [docker/backend.Dockerfile](docker/backend.Dockerfile) (`JAVA_TOOL_OPTIONS=-Xmx512m`) and [docker/frontend.Dockerfile](docker/frontend.Dockerfile).

### 3. Backend Services
- **`services/api-gateway` (`:8080`)**: OIDC + PKCE login, `APIRAT_SESSION` cookie, CSRF (`GET /api/v1/auth/csrf`), session endpoint (`GET /api/v1/auth/session` — never leaks tokens), RP-initiated logout (`POST /api/v1/auth/logout`), `RequestIdWebFilter`, `TokenRelay` routes to all 5 services, `/internal/**` blocked (`denyAll`), `GatewaySecurityAndRoutingTest`.
- **`services/user-service` (`:8081`, `user_db`)**: Flyway `V1__init_user_schema.sql` (`users`, `outbox_events`, `processed_events`), Clean Architecture (`UserAccount`, `UserBlockedException`, `SyncCurrentUserUseCase`, `JdbcUserAccountRepository` via `JdbcClient`), JWKS resource server + realm role converter, `GET /api/v1/users/me`, `GET /api/v1/admin/users` (`ADMIN` only), `ProblemDetailExceptionHandler`, `CleanArchitectureTest`, `UserServiceIntegrationTest` (Testcontainers PostgreSQL 18).
- **`services/catalog-service` (`:8082`, `catalog_db`)**: Clean Architecture packages, Flyway `V1__init_event_infra.sql`, JWKS security (public `GET /api/v1/products/**`, `/api/v1/categories/**`, `/api/v1/shops/**`; `SELLER` on `/api/v1/seller/**`; `ADMIN` on `/api/v1/admin/**`), `Clock` bean, `RequestIdFilter`, `CleanArchitectureTest`, `CatalogServiceIntegrationTest`.
- **`services/inventory-service` (`:8083`, `inventory_db`)**: Clean Architecture packages, Flyway `V1__init_event_infra.sql`, JWKS security (`SELLER` on `/api/v1/seller/**`), `Clock` bean, `RequestIdFilter`, `CleanArchitectureTest`, `InventoryServiceIntegrationTest`.
- **`services/order-service` (`:8084`, `order_db`)**: Clean Architecture packages, Flyway `V1__init_event_infra.sql`, JWKS security (`CUSTOMER` on `/api/v1/orders`), `Clock` bean, `RequestIdFilter`, `CleanArchitectureTest`, `OrderServiceIntegrationTest`.
- **`services/mock-payment-service` (`:8085`, `payment_db`)**: Clean Architecture packages, Flyway `V1__init_event_infra.sql`, JWKS security + simulation modes skeleton (`SUCCESS`, `FAILURE`, `TIMEOUT`), `Clock` bean, `RequestIdFilter`, `CleanArchitectureTest`, `MockPaymentServiceIntegrationTest`.

### 4. Frontend (`frontend/` — Port `4200`)
- Angular `22.3.x` with `@angular/ssr`:
  - `RenderMode.Server` for `/` and `/products/:slug` (SSR for public product pages).
  - `RenderMode.Client` for `/seller`, `/admin`, `/unauthorized`.
- Tailwind CSS `v4` (`@tailwindcss/postcss`, `src/styles.css` `@theme` tokens: `--color-brand-primary: #881337`, `--color-brand-accent: #fed7aa`, `--color-danger: #d11f1f`, `--color-surface-canvas: #fdf8f6`).
  - Brand fill applied **only** on top header, primary `ShopButtonComponent`, and storefront hero banner.
  - Mobile-first `2 / 3 / 5` product grid (`grid-cols-2 md:grid-cols-3 xl:grid-cols-5`).
  - Mobile bottom navigation with `viewport-fit=cover` and `pb-[env(safe-area-inset-bottom)]`.
  - Desktop top header for customers; desktop sidebar (`workspace-sidebar`) for `/seller` and `/admin`.
- Signals `AuthStore` (`src/app/core/auth/auth.store.ts`), `requireRole` functional route guard (`role.guard.ts`), BFF credentials + XSRF configuration, proxy config (`proxy.conf.json`), Vitest specs (`app.spec.ts`, `role.guard.spec.ts`), and Playwright config (`playwright.config.ts`).

### 5. CI Pipeline
- [.github/workflows/ci.yml](.github/workflows/ci.yml): LF line-ending check + Backend `./mvnw -B verify` (`-Xmx512m`) + Frontend `npm ci`, Vitest `npm test -- --watch=false`, and SSR `npm run build`.

### 6. Phase 1 Verification Results (`2026-12-22`)
- **Backend (`.\mvnw.cmd -B verify`)**: `BUILD SUCCESS` across all 8 Maven modules (`27/27` JUnit 5 + ArchUnit + Testcontainers PostgreSQL 18 tests passed).
- **Frontend (`npm.cmd test -- --watch=false` & `npm.cmd run build`)**: Vitest `2/2` suites (`4/4` tests) passed; Angular 22 SSR production bundle built cleanly (`dist/frontend/browser` & `dist/frontend/server/server.mjs`).
- **Docker Compose & Scripts**: `docker compose config --quiet` passed; `mvnw` and `docker/postgres/init-multi-db.sh` verified pure `LF`.

---

## Phase 2 Deliverables Completed

- **`user-service`**: `V2__seller_applications.sql`; apply / view own application / admin list, approve, reject (`/api/v1/seller-applications`, `/api/v1/admin/seller-applications`), `PATCH /api/v1/admin/users/{id}/block`. Approval grants the Keycloak `SELLER` role (keeps `CUSTOMER`) through the `apirat-user-admin` service account; if Keycloak fails the request returns `503` and nothing is stored. Outbox publisher for `user.seller-approved.v1` and `user.blocked.v1`.
- **`catalog-service`**: `V2__catalog_schema.sql` (6 seeded categories); idempotent consumers with `-dlt` topics; public listing (search, category, sort, paging), product and shop reads; seller shop (`GET|PATCH /api/v1/seller/shop`) and product CRUD with `version` optimistic locking; admin block / soft delete; emits `catalog.variant-created.v1` (`VariantCreatedEvent` in `shared-contracts`). The Phase 1 stub `CatalogBoundaryController` was removed.
- **`frontend`**: `/sell` (apply, status, rejection reason, reapply), `/seller` (shop fee, products), `/seller/products/new|:id` (option groups + variant matrix), `/admin/seller-applications|users|products`, SSR listing and product detail with real `404`. `server.ts` proxies `/api`, `/oauth2`, `/login` to the gateway (`API_GATEWAY_INTERNAL_URL`), as `proxy.conf.json` does in development.
- **Infra**: gateway routes `/api/v1/seller/shop/**` to catalog; Keycloak has a fixed public issuer (`KC_HOSTNAME`) and accepts the `http://localhost:4200` login redirect; `NG_ALLOWED_HOSTS=localhost` for the frontend container (Angular SSR rejects unlisted hosts).

### Behaviour the next phases rely on
- `shops.id` equals the approved seller application id. A product without options has exactly one variant with empty `optionValues`.
- Variants are retired (`active = false`), never deleted, so stock and order rows can keep referring to them.
- Limits: 3 option groups, 20 values per group, 100 variants per product. A new shop's shipping fee is `0` until the seller changes it.
- The `SELLER` role arrives with the next login, so an approved seller must log out and in once.
- `seller1` is seeded with the `SELLER` role but has no shop until they apply and are approved.
- There are no product images; the spec does not define them. Pages show the product's initial.
- Public catalog `GET`s are sent without credentials on purpose: Angular does not reuse credentialed SSR responses in the browser.
- Keycloak imports the realm only into an empty database. A volume created before Phase 2 needs a realm re-import (or the same changes made by hand) before seller approval works.

### Phase 2 Verification Results (`2026-12-22`)
- **Backend (`mvnw -B -T 3 verify`)**: `BUILD SUCCESS`, 8 modules, `49/49` tests.
- **Frontend**: Vitest `14/14` tests; SSR production build succeeds.
- **Live flow**: `28/28` browser checks through the production SSR server on `:4200` with the real gateway, user and catalog services, PostgreSQL, Kafka and a cleanly imported Keycloak: login, apply, reject, reapply, approve, seller login, create/edit product, SSR pages, block/unblock product and user. SSR and the login redirect were also checked under `ng serve`.
- **Not run**: `docker compose --profile app` (container images) and `npm run e2e` (the pinned Playwright browser is not installed on this machine; the spec needs the gateway and catalog running and is not part of CI).

---

## Phase 3 Deliverables Completed

- **Saga** (order-service owns the state and decides every step; inventory and payment react to its status events, see [saga.md](docs/concepts/saga.md); all events through the outbox):
  1. `POST /api/v1/checkout` stores one checkout and one order per shop in `PENDING_STOCK`.
  2. `inventory-service` reserves every line or none and answers with `inventory.reservation-decided.v1`.
  3. Reserved: `PENDING_PAYMENT` with a 15 minute deadline, bought lines leave the cart. Not reserved: `CANCELLED` / `OUT_OF_STOCK`.
  4. `mock-payment-service` opens a payment for the server-side amount and answers a charge with `payment.decided.v1`.
  5. Succeeded: `PAID`, stock is committed. Failed: `CANCELLED` / `PAYMENT_FAILED`, stock is released and the cart is restored.
  - Every state change is published as `order.checkout-status-changed.v1`, keyed by checkout id so consumers see the steps in order.
- **`order-service`**: `V2__cart_and_checkout.sql`; cart (`/api/v1/cart`, `/api/v1/cart/items/**`), checkout (`POST /api/v1/checkout`, `GET /api/v1/checkout/{id}`), customer order list (`GET /api/v1/orders`), `PaymentExpiryJob`. Reads catalog and stock over REST with 1 s connect / 2 s read timeouts, relaying the user's token and `X-Request-Id`; answers `503` when they are down.
- **`inventory-service`**: `V2__inventory_schema.sql`; zero-stock row per variant from `catalog.variant-created.v1`; public `GET /api/v1/inventory/availability?variantIds=`; seller `GET /api/v1/seller/inventory?productId=` and `PUT /api/v1/seller/inventory/{variantId}` (`onHand`, `expectedOnHand`; a stale expected value returns `409`).
- **`mock-payment-service`**: `V2__payment_schema.sql`; `GET /api/v1/payments/{checkoutId}`, `POST /api/v1/payments/{checkoutId}/charge` with `SUCCESS` / `FAILURE` / `TIMEOUT` and `Idempotency-Key`.
- **`catalog-service`**: `GET /internal/v1/variants?ids=` (needs a token; `/internal/**` stays blocked at the gateway).
- **`frontend`**: add to cart with live stock on the product page, `/cart`, `/checkout/:id` (polls the saga, simulated payment buttons), `/orders`, `/seller/products/:id/stock`.

### Behaviour the next phases rely on
- `checkouts` holds the payment; `orders` is the per-shop part and already stores `seller_keycloak_sub` for the seller order list. Checkout transitions move all orders of a checkout together; after payment each order moves on its own (Phase 4).
- `expectedTotal` in the checkout request is what the customer saw. A different server total returns `409`; it is never used as the price. Phase 5 discounts must be included in it.
- `TIMEOUT` emits nothing, leaves the payment `PROCESSING` and can be retried with a new key. `FAILURE` is final for that checkout.
- The 15 minute payment expiry was planned for Phase 4 but is **already implemented**, because a timed-out payment would otherwise hold stock forever (`app.checkout.payment-window`).
- When a checkout is cancelled after its charge succeeded, `mock-payment-service` marks the payment `REFUNDED` in full.
- Stock for `PAID` orders has left `on_hand`. Cancelling a paid order adds it back (Phase 4).
- The checkout asks for recipient name, phone and address. The specification does not mention them; they are stored on `checkouts`.
- Limits: 50 different items per cart, quantity 1–99.

### Phase 3 Verification Results (`2026-12-22`)
- **Backend (`mvnw -B -T 3 verify`)**: `BUILD SUCCESS`, 8 modules, `67/67` tests, including 20 concurrent checkouts for 5 units (no oversell, no deadlock) and duplicate events.
- **Frontend**: Vitest `16/16` tests; SSR production build succeeds.
- **Live flow**: `28/28` browser checks through the production SSR server with all six services, PostgreSQL, Kafka and Keycloak: product creation, stock page, two-shop cart, success, timeout then retry, failure, expiry, stock taken before checkout, price change. One shop was created through the UI, the second was inserted with SQL; expiry was triggered by moving the deadline in the database.
- **Not run**: `docker compose --profile app` (container images; `docker compose config` passes) and `npm run e2e`.

---

## Phase 4 Deliverables Completed

- **`order-service`**: `V3__order_lifecycle.sql`; `OrderLifecycleUseCase` with per-order conditional updates.
  - Customer: `POST /api/v1/orders/{id}/cancel` (only `PAID`), `POST /api/v1/orders/{id}/complete` (only `SHIPPED`), `POST /api/v1/checkout/{id}/cancel` (only before payment; cancels everything and restores the cart).
  - Seller: `GET /api/v1/seller/orders?status=`, `POST /api/v1/seller/orders/{id}/ship`.
  - `OrderTimeoutJob`: `PAID` for 7 days is cancelled and refunded (`NOT_SHIPPED`), `SHIPPED` for 7 days becomes `COMPLETED` (`app.order.ship-within`, `app.order.complete-after`).
- **Refund** (over Kafka): `order.order-cancelled.v1` makes `mock-payment-service` refund the order total (items + shipping fee) and `inventory-service` put the units back on sale; `payment.refund-status-changed.v1` brings the result back to `orders.refund_status`.
- **`mock-payment-service`**: `V3__order_refunds.sql`; one refund per order, `PARTIALLY_REFUNDED` / `REFUNDED`, `POST /api/v1/payments/refunds/{orderId}/retry` with `Idempotency-Key`.
- **`frontend`**: cancel, confirm and refund retry on `/orders`, cancel on `/checkout/:id`, `/seller/orders`.
- **Fixed from Phase 3**: paying within about a second of the reservation could answer "Payment not found", because the payment is opened by an event. `ShopApi.pay` now waits and repeats with the same key.

### Behaviour the next phases rely on
- `checkouts.status` stays `PAID` after payment; from then on only `orders.status` changes. "Every order in the checkout is cancelled" (Phase 5 coupon return) must be computed from `orders`.
- `orders.total` is what gets refunded. Phase 5 must store the discounted total per order, or refunds will exceed the payment (the database refuses that).
- Repeating ship / complete / cancel returns the order unchanged, so these endpoints take no `Idempotency-Key`. The first refund attempt uses the event id as its key.
- The cancel request may carry `simulatedRefundOutcome` (`SUCCESS` by default). A failed or unanswered refund stays owed until the customer retries; nothing retries it automatically.
- Sellers see only orders that were paid, and the customer's address only while an order is `PAID` or `SHIPPED`.

### Phase 4 Verification Results (`2026-12-22`)
- **Backend (`mvnw -B -T 3 verify`)**: `BUILD SUCCESS`, 8 modules, `74/74` tests, including ship and cancel racing on the same order.
- **Frontend**: Vitest `18/18` tests; SSR production build succeeds.
- **Live flow**: `19/19` browser checks through the production SSR server with all six services. Shops, products and stock were inserted with SQL; the 7 day timeouts were triggered by moving timestamps in the database, with the job polling every 3 seconds instead of 60.
- **Not run**: `docker compose --profile app` (container images; `docker compose config` passes) and `npm run e2e`.

---

## Phase 5 Deliverables Completed

- **`order-service`**: `V4__coupons.sql` (`coupons`, `checkout_coupons`, discount columns on `checkouts` and `orders`). Rules live in the domain: `Coupon` (eligibility, discount, allocation), `CouponSelection` (one per type, one issuer, fallback), `Quote` (price per shop).
  - Customer: `GET /api/v1/coupons?shopIds=`, `POST /api/v1/checkout/preview`, optional `couponCodes` on `POST /api/v1/checkout`.
  - Admin: `GET|POST /api/v1/admin/coupons`, `PUT /api/v1/admin/coupons/{id}/active`. Seller: the same under `/api/v1/seller/coupons`.
- **`catalog-service`**: the internal variant lookup also returns `mall`. `order-service` finds a seller's shop with the existing `GET /api/v1/seller/shop`.
- **`mock-payment-service`**: `V4__free_orders.sql`; a refund of 0 is accepted, because a coupon can make an order free.
- **`frontend`**: coupons in the cart (pick, type a code, reason for removal, replacement), discount on order cards, `/seller/coupons`, `/admin/coupons`.

### Behaviour the next phases rely on
- Only the preview replaces a coupon. Placing a checkout with a coupon that no longer applies answers `409`, so nothing changes behind the customer's back.
- A removed `SHOP` coupon is replaced only by a `PLATFORM` coupon of the same `type`, and not while another `SHOP` coupon is still used (same-issuer rule).
- `min_spend` counts goods only, without shipping, and for `MALL` coupons only the goods of Mall shops.
- Coupon terms cannot be edited, only stopped and resumed. A stopped coupon does not affect checkouts already placed.
- `usage_limit` is for all customers together; there is no limit per customer.
- Uses are taken when the checkout is placed and returned when every order is cancelled, also before payment, unless the coupon has expired.
- `min_tier` works in the API and the domain, but `CheckoutUseCase` passes `NO_MEMBERSHIP`, so nobody can use such a coupon before Phase 6. The admin page does not offer the field yet.
- `MALL` coupons already work from `shops.is_mall`; nothing sets that column before Phase 7.

### Phase 5 Verification Results (`2026-12-22`)
- **Backend (`mvnw -B -T 3 verify`)**: `BUILD SUCCESS`, 8 modules, `89/89` tests, including 20 concurrent checkouts for 5 uses and the last two orders cancelled at the same moment.
- **Frontend**: Vitest `22/22` tests; SSR production build succeeds.
- **Live flow**: `20/20` browser checks through the production SSR server with all six services. Coupons were created in the UI; shops (one marked as Mall), products and stock were inserted with SQL.
- **Not run**: `docker compose --profile app` (container images; `docker compose config` passes) and `npm run e2e`.

---

## Phase 6 Deliverables Completed

- **`user-service`** owns subscriptions (as HANDOFF says): `V3__subscriptions.sql` (`subscription_terms`, `subscription_purchases`), first Kafka consumer of this service (`payment.decided.v1`, with `-dlt`). Rules live in the domain: `Subscription` (what can be bought), `SubscriptionTerm` (calendar months, prorated price, quota month).
  - `GET /api/v1/subscriptions/me` (term, next term, pending purchase, plans, offers), `POST /api/v1/subscriptions/purchases`, internal `GET /internal/v1/memberships/me`.
  - Prices, quotas, payment window and time zone: `app.subscription.*` in `application.yml`.
- **`mock-payment-service`**: opens a payment for `user.subscription-purchase-changed.v1` under the purchase id, so `POST /api/v1/payments/{id}/charge` works unchanged. A replaced purchase is closed, or refunded when it was already charged.
- **`order-service`**: `V5__member_coupon_quotas.sql`; tier and quota are asked from `user-service` (`USER_SERVICE_URI`), only when a member coupon is involved. New removal reason `QUOTA_USED_UP`, `GET /api/v1/coupons/quota`.
- **`frontend`**: `/membership`, quota line in the cart, minimum tier in the admin coupon form. The simulated payment buttons are now shared with the checkout page (`payment-simulator.component.ts`).

### Behaviour the next phases rely on
- Upgrade: same billing period only, same end date, price = (new full price − current full price) × time left / term length. Same or lower tier: full price, starts when the current term ends. Only one term can be paid in advance; after an upgrade that paid term stays as it is.
- An unpaid purchase never blocks anything: choosing another plan replaces it. It expires after 15 minutes.
- The quota month starts on the day the term started (Asia/Bangkok), not on the 1st. An upgrade keeps the month and the uses, only the limit grows.
- Every coupon with a `min_tier` counts as one use, so a product and a shipping coupon in one checkout count as two.
- Uses return together with the coupon (all orders cancelled, coupon not expired), to the month they were taken from.
- Without `user-service`, a checkout with a member coupon answers `503`; all other checkouts work.
- `PaymentDecidedEvent.checkoutId` may be a subscription purchase. Consumers must ignore ids they do not know.
- A paid subscription cannot be cancelled or refunded; the specification does not mention it.

### Phase 6 Verification Results (`2026-12-22`)
- **Backend (`mvnw -B -T 3 verify`)**: `BUILD SUCCESS`, 8 modules, `107/107` tests, including 12 concurrent checkouts for a quota of 2.
- **Frontend**: Vitest `24/24` tests; SSR production build succeeds.
- **Live flow**: `23/23` browser checks through the production SSR server with all six services: decline, timeout, join, quota, refund, upgrade, downgrade. Shops, products and stock were inserted with SQL, and the term dates were moved with SQL to test the half-term price and the change of term.
- **Not run**: `docker compose --profile app` (container images; `docker compose config` passes) and `npm run e2e`.

---

## Phase 7 Deliverables Completed

- **`catalog-service`**: `V3__mall_applications.sql`, `ManageMallUseCase`. Status: `PENDING` -> `APPROVED` or `REJECTED`; `APPROVED` -> `REVOKED`. Approving and revoking set `shops.is_mall` in the same transaction.
  - Seller: `GET|POST /api/v1/seller/shop/mall-application`.
  - Admin: `GET /api/v1/admin/mall-applications?status=`, `POST .../{id}/approve`, `/reject` and `/revoke` (both with a reason).
- **`order-service`**: the cart response also says `mall` per shop. Coupon rules did not change.
- **`frontend`**: application panel in Seller Center, `/admin/mall`, `Mall` badge on product cards, the product page and the cart.

### Behaviour to know
- Decided here, because the specification has one line about Mall: any shop whose seller is not blocked may apply, with one text field and no documents or fee; a rejected or revoked shop may apply again; an admin can revoke.
- Joining or leaving affects new checkouts only. A placed checkout keeps its discount. A cart that still uses a `MALL` coupon after the shop left gets `409` and shows the full price again.
- Mall status does not change when a seller is blocked; the shop's products are hidden anyway.
- A shop with `is_mall` set by SQL has no application, so it cannot be revoked in the admin page.
- Order cards show no badge: an order does not store whether the shop was in Mall.

### Phase 7 Verification Results (`2026-12-22`)
- **Backend (`mvnw -B -T 3 verify`)**: `BUILD SUCCESS`, 8 modules, `112/112` tests.
- **Frontend**: Vitest `27/27` tests; SSR production build succeeds.
- **Live flow**: `22/22` browser checks through the production SSR server with all six services: apply, reject, apply again, approve, badges, `MALL` coupon, revoke while the coupon is in an open cart. Shops, products and stock were inserted with SQL.
- **`e2e/storefront.spec.ts`**: `2/2` with an installed Chromium 1259 and a temporary config. `npm run e2e` itself fails to start: the browser versions of Playwright 1.66 (for example WebKit 2413) are not installed, so the mobile Safari project never ran.
- **Not run**: `docker compose --profile app` (container images).

### Demo data
- `node scripts/seed-demo.mjs` fills Keycloak and all five databases (see README). It writes rows directly, without events, and never changes existing rows. A new column or table that the pages need must be added there too.
- `--products 1000` adds numbered models of the same products (1,917 variants), for search and paging.

---

## Phase 9 (Refactor and hardening)

### Product listing for large catalogs (`2026-12-22`)
- **Before**: `JdbcProductSearch` read the variants of every matching product before it sorted and cut the page.
- **`V4__product_listing_scale.sql`**: `products.min_price` with an index, and a `pg_trgm` index on the product name.
- `min_price` is a copy of the lowest active variant price. `JdbcProductRepository` writes it with the variants; anything else that changes variant prices must do the same.
- The page is cut first, then variants are read for the products on it. Shop names are searched before the products, otherwise PostgreSQL does not use the name index.

Response time of `catalog-service` with 100,000 products (temporary database, one request at a time, median):

| Request | Before | After |
|---|---|---|
| Newest, page 1 | 45 ms | 30 ms |
| Newest, last page | 386 ms | 116 ms |
| Cheapest first, page 1 | 425 ms | 30 ms |
| Cheapest first, last page | 525 ms | 144 ms |
| Search by product name | 125 ms | 15 ms |
| Search by shop name | 108 ms | 17 ms |
| Search, cheapest first | 252 ms | 97 ms |
| Search with one letter | 69 ms | 56 ms |

- With 1,000 products nothing was slow before either (about 15 ms through the gateway).
- Still grows with the catalog: far pages, the total count, and searches shorter than three letters.
- Same answers as before: 1,287 requests compared between both versions, with 1,000 and with 100,000 products.
- **Tests**: `mvnw -B -T 3 verify` `114/114`; `6/6` browser checks on the running system.
- **Not measured**: many orders, stock, simultaneous users. The gateway keeps logins in memory, so it cannot run as several copies yet.

### Product pictures (`2026-12-22`)
- `V5__product_image.sql`: `products.image_url`, optional. Cards and the product page show it (`product-image.component.ts`), or the first letter of the name as before. A seller edit keeps it.
- The pictures are static files of the frontend, created outside this repository's code from `scripts/product-images.md`. `seed-demo.mjs` sets the address, with a hash so that a replaced file is loaded again.
- Uploads by sellers, and pictures in cart and orders, came later: see "Uploaded pictures" below.
- All 48 pictures are in the repository (1.5 MB).
- **Tests**: backend `115/115`, Vitest `28/28`, `4/4` browser checks with one sample picture.

### Hardening (`2026-12-22`)
- **`PENDING_STOCK` deadline**: a checkout without an answer about its stock is cancelled after `app.checkout.stock-window` (5 minutes) with `STOCK_TIMEOUT`. A cancellation that reaches inventory before its request leaves a `RELEASED` reservation, so a late or replayed request never holds stock.
- **Shop page**: `/shops/:id`, rendered on the server, a real 404 for unknown shops.
- **`service-support`**: one copy of the outbox, `processed_events`, transactions, request ids, Kafka error handling and problem responses. Services import `ServiceSupportConfiguration`. It must not depend on business events (`ServiceSupportArchitectureTest`).
- **Cleanup job**: deletes published outbox rows after 7 days, ids of consumed events and decided dead letters after 30 (`app.event-history.*`).
- **Dead letters**: every service copies its own from the `-dlt` topics into `dead_letters`, with the root cause. `/admin/dead-letters` sends them again or discards them. After 14 days (`app.dead-letters.replay-within`) only discarding is possible; this must stay below the 30 days above, or a replay could apply an event twice.
- **Metrics**: `/actuator/prometheus` on the five domain services without a login, for the internal network only. The gateway does not route it and has no metrics itself. Alerts are in `docker/prometheus/alerts.yml`; nothing sends them anywhere yet.
- **Docker Compose**: the `app` profile works, with healthchecks. It uses the same ports as services started by hand, so stop those first.

### Uploaded pictures (`2026-12-22`)
- `PUT /api/v1/seller/products/{id}/picture`, stored in `product_pictures` of `catalog_db`. Limit 1 MB; JPEG, PNG or WebP, judged by the content. The browser crops to 800x800 and encodes again, which also drops the location data of phone photos.
- A picture has a fixed address and may be cached for 7 days. The latest five per product are kept, because orders show the picture of the day they were placed; an older one falls back to the first letter.
- An upload does not change the product version. Pictures of blocked products and sellers answer 404.

### Phase 9 Verification Results (`2026-12-22`)
- Backend `mvnw -B -T 4 verify`: `123/123`. Vitest: `45/45`. SSR build passes.
- Playwright `12/12` (Chromium and mobile Safari) against the full Compose stack with demo data: seller adds a product with a picture and stock, customer buys and pays, seller ships, customer receives.
- A broken event sent to the running stack was stored by both consumers of its topic and raised the `DeadLettersWaiting` alert. Replay is covered by an integration test with real Kafka.
- **Not measured**: load, many simultaneous users.

### Storefront and order screens (`2026-12-22`)
- **Phone navigation**: the bottom bar has icons, the cart, and only pages the user may open (`mobileLinks` in `app.ts`). Logout is only in the header. Seller pages have tabs on phones, because the sidebar with the coupon link is hidden there.
- **Sold out**: public `GET /api/v1/inventory/in-stock?productIds=` (at most 100) returns the products with units to sell; the product grid marks the others. Read in the browser, not part of the SSR page. No mark when inventory does not answer. `V5__stock_by_product.sql` adds the index.
- Inventory does not know about removed options. A product whose only stock is on a removed option is not marked in lists; its page still says that it is sold out.
- **Order cards**: number (first eight characters of the order id, same for customer and seller), date, and a colour per state. Searching for it came later, see "Ten improvements" below.
- **Tests**: backend `124/124`, Vitest `50/50`, SSR build passes. Clicked through on the running system at 375 and 1280 px.

### Selects and form fields (`2026-12-23`)
- **Selects**: `field-select` in `styles.css` replaces `field-input` on every `<select>`. They stay native; browsers with `appearance: base-select` also get the styled list, others show their own. The category row wraps, and scrolls without a scrollbar on phones (`scroll-row`).
- **Phone numbers**: `app-phone-input` shows a fixed +66, takes digits only and gives the national form (`0812345678`). `user-service` and `order-service` accept only that form (`ThaiPhoneNumber` in `shared-contracts`): mobile 10 digits, landline 9. Foreign numbers, spaces and dashes are refused.
- **Other fields**: `appOnly="digits | decimal | code | sku"` keeps other characters out while typing. It is a help, not a check: validators and the services still decide.
- Checkout, seller application and coupon forms say under each field what is wrong.
- **Tests**: backend `124/124`, Vitest `63/63`, SSR build passes. Typed into the running forms with Chromium at 375, 846 and 1280 px.

### Wine and peach theme (`2026-12-23`)
- The violet–pink gradient is gone: wine for the brand, peach behind the Mall badge and discounts. Pink used to mean both "brand" and "error"; errors and removing now have their own red.
- Tokens are named by role, so the next color change is only in `styles.css`. Paid and shipped orders are blue, to keep them apart from the brand color.
- **Tests**: Vitest `63/63`, SSR build passes. On 13 screens with four roles every visible text has a contrast of at least 4.5 (disabled buttons and placeholders were not measured).

### Ten improvements (`2026-12-23`)
- **Local only**: services listen on `127.0.0.1` (`SERVER_ADDRESS`), and so do all ports of `compose.yaml`. The frontend sends a Content Security Policy with a nonce per page (`security-headers.ts`), `nosniff`, and no framing. The policy is off under `ng serve`.
- **Admin users**: search by name or email, blocked filter, total. `GET /api/v1/admin/users` now answers a page (`items`, `totalItems`, ...) and no longer a list.
- **Shop settings**: `/seller/shop` changes name and description. A Mall shop cannot change its name, because the badge vouches for it.
- **Search engines**: description, Open Graph, canonical address, `/robots.txt`, `/sitemap.xml` (kept for 10 minutes). They use `PUBLIC_BASE_URL`.
- **Blocked seller**: `order-service` keeps `user_block_states` from `user.blocked.v1`; `BlockedSellerJob` cancels unpaid checkouts and refunds paid orders every 5 seconds (`SELLER_BLOCKED`). A checkout is paid as a whole, so goods of other shops go back to the cart. Shipped orders stay.
- **Orders**: customers and sellers find an order by the beginning of its number; customers also have tabs per state.
- **Coupons**: optional `starts_at` and `per_customer_limit`. The limit counts while the coupon row is locked, so it holds for simultaneous checkouts; a returned use does not count.
- **Product filters**: price range and Mall only, kept in the address.
- **Admin history**: `/admin/actions` reads `admin_actions` of user-service and catalog-service: who, what, why, when. Blocking a user or product and deleting a product need a reason; `DELETE /api/v1/admin/products/{id}` needs a body.
- **Traces and logs**: OpenTelemetry to Jaeger and Loki, off unless `OBSERVABILITY_ENABLED=true`. `outbox_events.trace_parent` carries the trace to the thread that publishes. Grafana shows one order on one page (`docker/grafana`). Settings: `observability.yml` in `service-support`. Jobs start no trace, and the gateway sends traces but no logs.
- **Fixed on the way**: the product form lost the SKU when the price was filled in before the page was drawn again.
- New migrations: user V6-V7, catalog V9-V10, inventory V6, order V10-V12, payment V7.
- **Tests**: backend `135/135`, Vitest `76/76`, SSR build passes, Playwright `18/18` (Chromium and mobile Safari) against a separate Compose stack with demo data. There, blocking `seller2` refunded both paid orders within 3 seconds, and one order could be followed through all six services.
- **Not measured**: load with traces switched on.

### Wallet, addresses and eighteen smaller and larger tasks (`2026-12-23`)
- **Wallet** (`mock-payment-service`, `WalletLedger`): customers top up at `/wallet`, pay a checkout or membership with it, and choose it for refunds. Sellers see `/seller/earnings` and withdraw. Rules: `HANDOFF.md`.
  - Repeating an `Idempotency-Key` never moves money twice. Too little money answers 409 `wallet-insufficient` and the payment stays `PENDING`.
  - `order.order-completed.v1` is new and carries the earnings; `refundToWallet` in `order.order-cancelled.v1` is optional, so older events still work. The rate is `app.order.commission-rate`.
  - Orders completed before this change pay nothing to the seller; there is no backfill.
  - `WalletCheckJob` compares balances with the ledger; the alert `WalletsMismatched` reports a difference.
- **Addresses**: up to 10 at `/addresses`, to choose from in the cart. An order keeps its own copy.
- **Pictures per option**: for values of the first option group; values without one show the product picture.
- **Refunds**: `RefundRetryJob` tries failed ones again, later each time, and gives up after five (12 hours at most between two); then the alert and the customer's button remain.
- **Alerts** go to Alertmanager and from there as emails to Mailpit (http://localhost:8025).
- **Logins in Redis** (`apirat:session`, 30 minutes): several gateways share them. The gateway needs Redis to start.
- **Keycloak login page** in Thai with the colors of the shop (`docker/keycloak/themes/apirat`). An existing realm needs two settings, see `README.md`.
- **Error texts**: services answer a code in `type`, `problem.ts` has the Thai text.
- **Screens**: page titles, a 404 page with status 404, clearer lists for sellers and admins.
- New migrations: user V8, catalog V11-V12, inventory V7, payment V8-V9.
- **Load test** (`load-test/shop.js`, see `README.md`), whole system on one Windows PC with Docker: 40 visitors and 7 customers for 55 seconds, 85 requests per second, none failed. p95: pages 92 ms, API 36 ms, order ready to pay 2.1 s, paid 1.9 s (the outbox is polled every second). Every wallet matched its ledger afterwards. This is not the limit of the system; nobody looked for it.
- **Tests**: backend `154/154`, Vitest `87/87`, SSR build passes, Playwright `18/18` (Chromium and mobile Safari) against a separate Compose stack. The shopping test now pays by wallet and checks the seller's earnings.
- **Not checked**: Firefox (done later, see below).

### Sales, pictures, receipts and seven more tasks (`2026-12-23`)
- **Sale**: `sale` (`startsAt`, `endsAt`) on a product and `salePrice` on its variants. `SalePriceSql.CURRENT_PRICE` decides in SQL and `Product.priceAt` in Java, always by the clock, so nobody pays a wrong price.
  - `products.min_price` stays the copy for sorting and filtering. `SalePriceJob` (`app.sale.poll-interval-ms`, 15 seconds) updates it when a sale starts or ends: until then a list may be sorted by the old price, but shows the right one.
  - An edit through the API without `sale` ends the sale.
- **Free shipping**: `shops.free_shipping_from`, set together with the fee (`PATCH /api/v1/seller/shop`; without `freeShippingFrom` it is switched off).
- **Hide a product**: `products.hidden`, `PUT /api/v1/seller/products/{id}/hidden`. Hidden products are gone for customers and cannot be bought; paid orders go on.
- **Further pictures**: up to 8 per product. They stay until the seller removes them, unlike old main pictures.
- **Small pictures**: `?size=small` gives a JPEG of 400 px, made at the upload (`SmallPicture`). Older pictures, small ones and WebP files sent straight to the API have none; then the original is sent. The seller form always sends JPEG.
- **Buy now, buy again**: both use the cart and open it with `?only=<variant ids>`; the rest of the cart stays, unselected. Buying again uses the prices of today.
- **Receipt**: `/orders/:id/receipt` for orders that were paid, made for printing. It is not a tax invoice.
- **Admin orders**: `/admin/orders` finds an order by the beginning of its number or the phone of the recipient. Read-only.
- **Backup and restore**: `scripts/database.mjs`, see `README.md`.
- **Vulnerabilities**: `scripts/scan.mjs`, `security.yml` and Dependabot, see `README.md`. The first scan found 3 serious ones in `lz4` and `snappy` (from `kafka-clients`, now set in `pom.xml`), several in Alpine packages (upgraded during the build) and in `npm` (removed from the frontend image, which does not need it).
- **Browser tests** also run in Firefox, and `accessibility.spec.ts` checks the main pages of every role with axe (WCAG 2.2 AA). It cannot find everything: nobody tried a screen reader.
- New migrations: catalog V20-V23, order V20. V13-V19 are free for work that was started at the same time and **must reach a database first**: Flyway refuses a lower number afterwards.
- **Tests**: backend `162/162`, Vitest `103/103`, SSR build passes, Playwright `41` passed and `7` skipped on purpose (Chromium, mobile Safari, Firefox) against a separate Compose stack. Backup and restore were tried there too: after a restore every table that was counted had its rows back, and a broken file changed nothing. Image scan: nothing serious left.

### Ten more tasks: accounts, parcels, reviews, returns and others (`2026-12-23`)
- **Accounts** (Keycloak): wait after 5 wrong passwords, rules for new passwords, forgotten password, and an email address that must be confirmed. Emails go to Mailpit, which now starts with the default Compose services. A realm that exists already gets the settings with `node scripts/update-realm.mjs`.
- **Parcels**: carrier and tracking number when a seller ships (`Shipment`), and a correction afterwards (`PUT /api/v1/seller/orders/{id}/shipment`). A correction does not move the deadline of the order.
- **Categories**: admins add, rename, sort and delete them at `/admin/categories`. Products of a deleted one move to another.
- **Rate limit** at the gateway (`GatewayRateLimitConfiguration`, `RATE_LIMIT_*`): per user, or per address for visitors. `TRUSTED_PROXY_HOPS` must match the proxies in front of it. Rendering a page on the frontend server is not limited.
- **Wishlist**: hearts and `/wishlist`, 200 products at most.
- **Seller dashboard**: sales per day, best sellers, and variants with 5 units or less.
- **Notifications**: `order.order-changed.v1` is new; `user-service` turns it into `/notifications` and the bell, and deletes them after 90 days.
- **Reviews**: `purchases` in `catalog_db` remembers who may write one, from the same event. Orders completed before this change give no right to it; the demo data adds it for its own orders.
- **Returns**: rules in `HANDOFF.md`. `order.order-returned.v1` is new and starts the refund. Not included: returning a part of an order, tracking the parcel back, and telling admins about a new dispute other than `/admin/returns`.
- **A new page for members** needs a line in `app.routes.ts`, `app.routes.server.ts` and `seo.ts`. `app.routes.server.spec.ts` fails when the second is forgotten: the server would answer 404.
- New migrations: user V9, catalog V13-V14, order V13-V14. They come before V20-V23 of the section above; continue after the highest number of a service.
- **Tests**, together with the section above: backend `185/185`, Vitest `121/121`, SSR build passes, Playwright `50` passed and `7` skipped on purpose, against a separate Compose stack. `accessibility.spec.ts` covers the new pages too. The load test still meets its limits with the rate limit switched on, at 81 requests per second (p95: pages 233 ms, API 75 ms).

### Ten tasks after that: chat, products by file, two-step login and others (`2026-12-23`)
- **Test coverage**: JaCoCo and V8 measure it, and the job `sonar` in `ci.yml` sends it. It does nothing until the secret `SONAR_TOKEN` exists, see `README.md`.
- **Answers to reviews**: `/seller/reviews`. Customers hear of the first answer only.
- **Returning a part of an order**: rules in `HANDOFF.md`. `order_return_items` says what; returns from before count as whole orders. Earnings and sales figures leave returned units out.
- **Back into stock**: the seller decides after a return was accepted. `order.return-restocked.v1` is new.
- **Disputes**: every admin gets a notification. `user-service` knows who is one from the last login, so an admin has to sign in once after this change.
- **Wishlist news**: `catalog.product-news.v1` is new. A sale that starts by the clock counts as well.
- **Two-step login**: `/security`. The gateway sends people to Keycloak with `kc_action` (`AccountActionRequestResolver`), which asks for the password again after 5 minutes. The realm needs no new setting.
- **My data**: `/security` downloads one JSON file, put together in the browser from `GET /api/v1/my-data/<service>`. **A new table with personal data belongs into `JdbcPersonalData` of its service**, for the export and for the deletion.
- **Deleting an account**: `user.account-deleted.v1` is new; every service erases its own part. The log of admin actions keeps old names.
- **Products by file**: `presentation/csv` in `catalog-service`, columns in `README.md`. `VariantCreatedEvent` has an optional `openingStock`. No pictures in the file.
- **Chat**: `/messages` and `/seller/messages` in `catalog-service`. The page asks for new messages every 4 seconds while it is visible; there is no push. Not included: pictures, and a way for admins to read or report messages. `catalog.chat-message-sent.v1` is new and does not carry the text.
- New migrations: user V10-V11, catalog V24-V25, order V21, payment V10.
- **Tests**: backend `211/211`, Vitest `133/133`, SSR build passes, Playwright `59` passed and `7` skipped on purpose, against a separate Compose stack. One test sets up the second step like a real app, signs in with it and deletes the account. The load test meets its limits three times (p95: pages 484-730 ms, API 160-180 ms). That is slower than above, but other Docker systems kept the PC busy: side by side, the old and the new frontend server took equally long.

### Ten larger tasks: storage, live updates, shipping, staff, English, deployment (`2026-12-23`)
- **Pictures in an object storage**: the container `storage` (SeaweedFS) speaks S3, so another one can replace it (`S3_*`). `product_pictures` keeps only what is known about a picture. A job moves pictures out of the database after the first start. The storage is not part of a transaction: `unused_pictures` notes every file before it is sent and when nothing uses it any more.
- **Chat** sends pictures too.
- **Live updates**: `GET /api/v1/live` in `user-service` sends server-sent events (`core/live-updates.ts`), only while the page is visible. Without a connection, pages ask now and then as before. `user.notification-created.v1` and `catalog.chat-changed.v1` are new and carry no text.
- **Search**: best match first, suggestions while typing (`GET /api/v1/products/suggestions`), and products with a similar name when nothing matches.
- **Shipping**: a shop offers one to several carriers, with a fee by zone and weight (`/seller/shipping`); the customer chooses. Rules in `HANDOFF.md`. Old fees became the carrier "other", and old products weigh 500 g until the seller changes it.
- **Parcels**: a simulated carrier moves every parcel one step further each minute (`PARCEL_STEP`), for returns as well.
- **Flash sale**: a sale can be limited, together and per customer. `order-service` counts under a lock (`sale_quotas`, `sale_claims`); the number in `catalog-service` is only for display. `order.sale-units-claimed.v1` is new.
- **Shop staff**: `/seller/staff` and `/staff-invitations`. Every service keeps a copy (`user.shop-staff-changed.v1`) and checks the permission itself (`ShopStaffFilter`), so the gateway no longer asks for the role `SELLER`.
- **Following shops and recommendations**: `/following`, "bought together" on the product page and suggestions on the front page. Followers hear of new products and sales.
- **English**: the same address below `/en`. Thai stays the language of the code; see the rules in `HANDOFF.md`. Emails and everything that people wrote stay as they are.
- **Deployment**: `DEPLOY.md`, `compose.production.yaml`, `scripts/production.mjs`, `scripts/deploy.sh` and `deploy.yml`. **Nothing runs on a public server yet**: provider, domain, email service and secrets are up to the owner. The setup was tried on one computer with its own certificate: registration, email, login, logout, first administrator, an update, a version that does not exist, and a broken version that went back by itself. Not tried: a real server, a real certificate, a real email service, and the workflow on GitHub.
- **Fixed on the way**: logging out now ends the login at Keycloak too (`KeycloakLogoutHandler`). Before, the next click on "log in" needed no password. Hearts, following and buying wait until it is known who is logged in.
- New migrations: user V12-V13, catalog V26-V30, inventory V8, order V22-V25. **A running system needs** `docker compose up -d` for the storage and `node scripts/update-realm.mjs` for the language of the login page.
- **Tests**: backend `244/244`, Vitest `146/146`, build in both languages passes. Playwright against a separate Compose stack: Chromium `25/25`, Firefox `19` passed and `6` skipped on purpose, mobile Safari `24` passed and `1` skipped. A backup was restored after all pictures had been deleted, and a picture came back byte for byte. The load test meets its limits at 103 requests per second (p95: pages 163 ms, API 47 ms). Scans of packages and images found nothing serious.
- **Faults that the browser tests had shown as "random" failures**, all fixed:
  - A return of one piece became a return of the whole order when a notification arrived while the form was open: the list was loaded again and the form forgot the number (`refund-form.component.ts`).
  - The average rating did not change after a review that was sent soon after opening the page: Angular answered with the copy that came with the page (`getProduct` now asks with `transferCache: false`).
  - The list of products that are running low stayed empty for shops with about 100 of them: the address was longer than the 4 KB that the gateway accepted, now 8 KB. This one is older than these ten tasks.
  - The language link led to the home page while a page was still loading. The server now remembers the language (`?lang=`), which also works before the page reacts to clicks.
  - The buttons to pay moved when the wallet appeared above them, and the address form in the cart moved with every choice.
- **Still so**: the browser tests need a computer that is not busy: with the processor at its limit, pages can take longer than the 5 seconds that a test waits. Running them dozens of times against one stack fills the cart of `customer2` (50 items).

### Ten more tasks: dark mode, bundles, emails, statistics, an app and others (`2026-12-24`)
- **Loading**: grey shapes in the size of what comes (`app-skeleton`), so pages stay where they are. `layout.spec.ts` measures it with slow answers. Since `2026-12-25` every page and section that loads has one, also forms and chats; `skeleton.component.spec.ts` checks those that were added then. Extras that may stay empty, such as recommendations and the flash sale, show nothing until they are there.
- **Dark mode**: see `HANDOFF.md`. `server.ts` writes the choice (cookie `theme`) into the page.
- **Reviews with pictures**: up to 4, in the object storage like all pictures.
- **Reports as CSV**: orders for the seller dashboard and movements of the wallet for `/seller/earnings`.
- **Stock history**: every change with its reason, in `inventory-service`. It starts with the migration; nothing is made up for earlier.
- **Reported chats**: `/admin/chat-reports`. Admins read a chat only while a report is open, and only as far as it went when it was reported.
- **Emails about orders**: paid, sent and refunded. They wait in `waiting_emails` until the mail server takes them. New dependency: `spring-boot-starter-mail` in `user-service`.
- **Bundles**: `/seller/bundles`, rules in `HANDOFF.md`. The discount is part of the price of a line (`order_items.discount`), so all formulas after it stay as they were.
- **Statistics**: views, carts and orders per product on the seller dashboard. Only counts per product and day are stored, nothing about who looked. Views before this change do not exist.
- **App**: installable, with a page for "no internet" (`public/sw.js`), and messages while the website is closed. Web Push is written with the JDK alone (`infrastructure/push`, RFC 8291 and 8292) and tested with the example of the standard. Only addresses of the known push services are accepted (`PushSubscription`). When a browser changes its address by itself, messages stop until the user switches them on again.
- New migrations: user V14-V15, catalog V31-V33, inventory V9, order V26-V27.
- **Tests**: backend `257/257`, Vitest `163/163`, build in both languages passes. Playwright against a separate Compose stack: Chromium `30/30`, Firefox `20` passed, mobile Safari `25` passed (the rest is skipped on purpose). In Firefox and Safari some tests had to run again, because other programs kept the PC busy. A real message went from a chat through the push service of Google to Chrome.
- **Not checked**: push messages in Firefox, Safari and on a real phone, and installing the app on one.

### Seventeen tasks: seeing what happens, speed, standing failures, and seven features (`2026-12-24`)
- **Health dashboard and metrics**: `/d/health` in Grafana. New exporters for PostgreSQL, Redis and Kafka, only with the profile `monitoring`. The gateway serves its metrics and health on port 8090, which is not published. Jaeger went back to 2.20.0, because Grafana 11 cannot read traces from newer ones.
- **Alerts** have tests (`alerts.test.yml`, also in CI). Traces now cover scheduled jobs, and the gateway sends its logs too (module `log-export`).
- **Limit and speed**: `load-test/limit.js`, numbers in `README.md`. What changed most: the frontend runs in several processes and shares pages that are the same for everybody for 5 seconds; events leave the outbox together (3,000 in 0.95 s instead of 19.8 s); searches with a typing mistake take 95 ms instead of 940 ms with 50,000 products.
- **Circuit breakers** between the services and in the gateway (Resilience4j, a new dependency).
- **Backup every night while the shop runs** (`docker/backup`, profile `backup`). Every file is read back before it counts. A restore sends the last events again.
- **Everything twice**: `compose.ha.yaml`, with a standby Redis and three sentinels. What it does not cover is in `README.md`.
- **Large files split**, without a change for anybody.
- **Recently viewed products**: only in the browser, never sent to be stored.
- **Shop holidays**: `/seller/shop`. **Reports** of products, reviews and questions: `/admin/content-reports`. **Questions**: on the product page and `/seller/questions`. **Tax invoice**: `/orders/<id>/tax-invoice`. **Points**: `/points` and in the cart. **Pre-orders**: in the product form. The rules are in `HANDOFF.md`.
- **A new page needs its path in `app.routes.server.ts`**, otherwise the server answers 404 (`app.routes.server.spec.ts` finds that), and in `seo.ts` when search engines shall not list it.
- New migrations: catalog V34-V37, order V28-V30.
- **Tests**: backend `287/287`, Vitest `187/187`, build in both languages passes. Playwright against a separate Compose stack that started empty: Chromium `33/33`, Firefox `22` passed, mobile Safari `27` passed (the rest is skipped on purpose). With everything running twice, one container of every service was killed and stopped in turn while requests came in: none failed. Scans of packages and images found nothing serious.
- **Not checked**: `compose.production.yaml` was only read by Docker Compose with the new parts, not started.

### Ten tasks: goals, contracts, updates without a stop, a standby database, and five for customers and sellers (`2026-12-24`)
- **What browsers notice**: speed of the pages and errors, sent to `POST /api/v1/browser-reports` of the gateway (`core/browser-reports.ts`), as metrics and log lines without a name or address. New dependency: `web-vitals`. Production builds have no source maps, so the stack of an error is hard to read; errors while the server renders a page are not reported here.
- **Goals**: `docker/prometheus/slo.yml`, dashboard `/d/goals`, with tests in CI.
- **Contracts**: samples of every event and internal answer in `shared-contracts/src/test/resources/contracts`; both sides are tested against them. The rule is in `HANDOFF.md`.
- **Updates without a stop**: `scripts/update.mjs`, also used by `scripts/deploy.sh`. PostgreSQL accepts 200 connections, because two versions run for a moment.
- **PostgreSQL standby**: `compose.ha.yaml` with Patroni and etcd (`docker/postgres-ha.Dockerfile`). Limits are in `README.md`.
- **Searches**: recent ones in the browser, popular ones from everybody. **Helpful reviews**. **Tax invoices of a shop**: `/seller/tax-invoices`. **Many orders at once** with labels to print: `/seller/orders/ship`. **Pre-orders sent apart**: a choice in the cart. The rules are in `HANDOFF.md`.
- Fixed on the way: the date on a tax invoice was the day in London, now it is the day in Thailand.
- New migrations: catalog V38-V39, order V31-V32. PostgreSQL restarts once for its new settings.
- Found by the browser tests, before anybody used it: the seller menu was printed on the parcel labels, and most reports of browsers were refused because they had no CSRF token yet.
- **Tests**: backend `331/331`, Vitest `194/194`, build in both languages passes. Playwright against a separate Compose stack: Chromium `33/33`, Firefox `22` passed, mobile Safari `27` passed (the rest is skipped on purpose). While requests came in, 14 containers were replaced in 266 s and none of about 14,000 requests failed. The main database was killed while orders were placed: all 1,181 confirmed ones were there afterwards. Scans of packages and images found nothing serious.
- **Not checked**: `compose.production.yaml` on a real server, and the browser tests with everything running twice.

### Ten tasks: books that agree, a million orders, checked types, passkeys, renewal, and nothing that runs only once (`2026-12-24`)
- **Nightly check of money and stock** across the services: `/admin/books`, event `order.books.v1`, alerts `StockMismatched`, `BooksDiffer` and `BooksNotCompared`.
- **Readable errors**: source maps stay on the server, which writes file and line into the log for errors of browsers and of its own pages. Alerts `BrowserErrors` and `PagesFailOnServer`.
- **A million orders**: indexes, and old additions to carts are deleted (V34). Search by phone number 1,538 -> 2.3 ms, a late page of a big shop 601 -> 8.5 ms, its counts 235 -> 22 ms, the count for admins 350 -> 59 ms.
- **Types of the website checked against the services**: `openapi/`, `frontend/api-types.mjs`, `api.check.ts`. It found one mistake: a payment can be `PARTIALLY_REFUNDED`. `shop-api.ts` is now three classes, for customers, sellers and admins.
- **Mutation tests** of the code about money (PIT, a new build plugin), also in CI, at least 90%.
- **Save for later**, **compare products**, **automatic renewal** from the wallet, **passkeys**. The rules are in `HANDOFF.md`.
- **Review after receiving**: confirming that an order arrived opens `/orders/{id}/review` (`2026-12-25`).
- **Cart and confirming apart** (`2026-12-25`): the cart selects goods by shop, with a bar at the bottom for coupons and the total. Coupons are chosen in a sheet that offers only usable ones. `/checkout` confirms the order and takes the payment method. `GET /api/v1/coupons` is gone; `POST /api/v1/checkout/coupons` took its place.
- Fixed on the way: after the first renewal of a token (5 minutes) the session had no roles any more, so customers were refused at the cart and admins at their pages until they signed in again (`GatewaySecurityConfiguration.longerLogins`).
- **Three Kafkas and two Keycloaks** in `compose.ha.yaml`. Limits are in `README.md`. Alert `KafkaCopiesMissing`.
- Found by killing them, and also fixed for the setup with one of each: every service refused everybody when Keycloak did not answer at the moment the keys were read again (every 5 minutes), logins waited up to 21 seconds for a Keycloak that was gone, and a login that Keycloak refused led to a page that does not exist.
- New migrations: payment V11, inventory V10, order V33-V35, user V16.
- Tested on 2026-12-24: backend 30 + 10 + 21 + 65 + 27 + 72 + 23 + 126, website 205, and in the browser with everything twice: Chromium 34, Firefox 22, mobile Safari 27 (the others are left out there on purpose). While people signed in and bought, each Keycloak was killed once (1 of 567 logins failed, the longest took 2.2 seconds, no order failed) and the leading Kafka (2 of 236 orders were not ready to pay within 15 seconds, no event was lost).

### Alerts on a public server (`2026-12-25`)
- **Profile `alerts`**: Prometheus, Alertmanager and the exporters, without dashboards, traces and logs. `production.mjs init` switches it on, and `docker/prometheus/alertmanager.sh` takes the mail server and `ALERT_EMAIL` from `.env`. An older `.env` needs `METRICS_DB_PASSWORD` (`DEPLOY.md`, "Hear about problems").
- Fixed on the way: `scripts/update.mjs` named the profile `app`, which replaced those in `.env`, so a deployment never updated the backup. `InstanceLost` took the old container of every rolling update for a lost one; it now compares with the usual number of the last hour.
- Tested with a separate copy of the production setup and a mail server that insists on STARTTLS and a login: a stopped service, a broken event and a rule added while it ran each led to an email. A rolling update replaced `order-service` and an exporter without a false alarm. The rule tests pass, and the new one fails with the rule from before. The profile used 109 MB of 3.5 GB a few minutes after the start, without customers.
- **Not tested**: a real email provider, a real server, and how much memory Prometheus needs after weeks.
- **Website, Caddy, Keycloak and storage** are asked by `blackbox-exporter` whether they answer (job `probes`), and count for `ServiceDown` and `InstanceLost` like the services. New alert `DiskAlmostFull` (85%). In `compose.production.yaml` each container keeps at most 100 MB of logs.
- Tested in the same way: with the website frozen and the other three stopped, one email named all four after 86 seconds, and another one said when they were back. The disk alert came with a limit lowered for the test. Updating the website and Keycloak raised no alarm. The new program takes 16 MB.
- **Not covered**: whether Caddy renews its certificates (only that it accepts connections), and the new probes with `compose.ha.yaml`, which was only checked as a configuration.

### Ten tasks with the tools of another project: failures of the database, going back in time, a runbook, logs, and checks of style (`2026-12-25`)
- **Limits for the database** (`service-support/src/main/resources/database.yml`): 3 s for a connection, 4 s for a lock, 30 s for a statement, 35 s without any answer. Customers get a 503 with `Retry-After` instead of waiting. Events wait while the database is away and no longer end as dead letters after a minute. Migrations have no limits.
- **Going back to a moment** on a public server: `node scripts/database.mjs at <time>` (`DEPLOY.md`, "Go back to a moment"). Alert `ChangesNotArchived`.
- **Runbook**: `docs/runbook.md` has a section for each of the 29 alerts, and CI fails when one is missing (`scripts/check-runbook.mjs`).
- **Only the cause arrives**: `inhibit_rules` in `alertmanager.yml`.
- **Logs and traces**: buttons between both in Grafana. Alloy brings the logs of what is not written in Java, without lines that look like a secret. Loki keeps a week on a volume.
- **CI also runs** ZAP on the website, a search for secrets (`scan.mjs secrets`), ESLint, Prettier, Spotless (Palantir), Checkstyle and actionlint. About 400 Java files got their new format, nothing else changed in them, and the links from the guides to the code moved along.
- Tested on 2026-12-25: backend 30 + 12 + 22 + 65 + 28 + 72 + 27 + 127, website 220, mutation tests 98% and 95%, in the browser Chromium 35 and Firefox with mobile Safari 50. In separate copies: rows were deleted and brought back from the minute before; a missing file of changes and a folder that cannot be written were noticed. With the database frozen under a running shop, answers came after 3.2 s, no event became a dead letter, and 18 alerts that only followed from it were held back. Two `ServiceDown` still arrived; the rule now covers them too, which was tested with alerts made by hand.
- **Not tested**: going back in time with a large database, Alloy with all programs of the shop, and the new steps on GitHub itself.
- **Known limit**: right after the cause is over, an alert that needs a few minutes to calm down, such as `ServerErrors`, can still arrive.

### Filters, subcategories, details and size charts (`2026-12-26`)
- **Filters and orders** in the shop: rating, ready to ship, options such as size and color, best selling, highest rated. New `GET /api/v1/products/options`.
- **Subcategories**: two levels, in the shop, the product form, CSV files and `/admin/categories`. New `PUT /api/v1/admin/categories/{id}/parent`, and `CATEGORY_MOVED` in the history.
- **Details and size chart** of a product, in the form of the seller and on the product page. `/compare` puts the details side by side.
- New migration: catalog V40. The demo data has five subcategories, details and size charts.
- With 100,000 products in a temporary database (time in PostgreSQL only): a page of best selling, highest rated, ready to ship or a main category takes less than 1 ms. Filtering by a size that half of them have went from 453 to about 1 ms a page, with a second check that finds the products by option first. The exact number of such a large result takes 0.5 to 1.3 s and is kept for a minute.
- Tested on 2026-12-26: catalog-service 81, website 262, lint and the build in both languages. In Chromium, wide and narrow: the shop, product and compare pages with the real catalog-service and demo data; the admin page and the product form with made-up answers. V40 was applied to a database with purchases.
- **Not tested**: the browser tests with all services, and the demo script with all databases.

### Ten additions for customers, sellers and admins (`2026-12-26`)
- **Stock per size in the filter**: `inventory.product-stock-changed.v1` names the variants that can be bought, and catalog keeps `product_variants.in_stock`.
- **Reviews by stars or with pictures**, with a bar for every number of stars.
- **Exchange for another size**: new order states `EXCHANGE_REQUESTED` and `EXCHANGE_ACCEPTED`, two new events between order and inventory, see [returns](docs/concepts/returns.md).
- **Gifts**: a message, and a slip for the parcel without prices.
- **Drafts and planned sales**: a job in catalog-service puts products on sale at their time.
- **Prices and stock in one table** at `/seller/products/table`.
- **Saved answers** in the chat of a shop.
- **Page of a shop**: cover picture, featured products and own groups, arranged at `/seller/front`.
- **Overview for admins** at `/admin/overview`, the first page of the admins now.
- **Admins need an authenticator app**, and a login of the last 30 minutes to change something. The gateway checks both. `admin1` of the realm has an app with a public secret (`README.md`); an existing Keycloak needs `node scripts/update-realm.mjs` and an app added at `/security`.
- New migrations: catalog V41 to V43, inventory V11, order V36. The demo data has a gift, shop pages and saved answers, and tells catalog what is in stock, which it did not before.
- Limits: an exchange covers all units of one variant, stays within the product and costs the same; a draft still needs a name, a category, a SKU and a price.
- Tested on 2026-12-26: all backend modules (411 tests), mutation tests, website 275, lint, and the build in both languages. All browser tests ran against the full Docker stack with the demo data in Chromium, Safari on a phone and Firefox; the ones that failed first were corrected and passed when run again.

### Cash on delivery and seven more additions (`2026-12-26`)
- **Cash on delivery**: see [the guide](docs/concepts/cash-on-delivery.md). New event `order.cash-collected.v1`, and `POST /api/v1/seller/orders/{id}/not-accepted`.
- **Coupons to collect** at `/coupons`, on the pages of shops and products, with a reminder a day before they expire.
- **Reminder to write a review**, 3 days after an order was completed.
- **Low stock**: a notification with a limit for each product (`inventory.stock-low.v1`).
- **Automatic answer in the chat** outside the opening hours, and how fast a shop usually answers.
- **Product video**, one clip for each product.
- **Banners on the home page** at `/admin/banners`, and **synonyms with searches that found nothing** at `/admin/search`.
- New migrations: catalog V44 to V47, inventory V12, order V37 and V38, payment V12. The demo data has two orders with cash on delivery, collected coupons, an automatic answer, synonyms and searches in vain.
- Limits: a shop cannot switch cash on delivery off; videos are not converted; new values such as `CONFIRMED` reach a `user-service` of the version before as failed events, so update that service first.
- Tested on 2026-12-26: all backend modules (439 tests), website 285, lint, and the build in both languages. All browser tests ran against the full Docker stack with the demo data: Chromium 41 and mobile Safari 33 passed; in Firefox 7 of 27 waited longer than 5 seconds for a page while other programs kept the PC busy, and passed when run again one at a time. Mutation tests: 93% and 98% killed.

---

## Next Steps

Known limits: without `compose.ha.yaml`, losing Redis signs everybody out and losing PostgreSQL, Kafka or Keycloak stops the shop or a part of it; the storage always runs once; alerts run on the same server as the shop, so nobody hears about it when the whole server is gone.
