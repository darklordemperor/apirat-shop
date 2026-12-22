# Apirat Shop — Multi-Agent Progress Tracker

Last updated: `2026-12-22` (Phase 2 completed by **Claude Code**)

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
| **3** | Inventory per variant & reservations, multi-shop cart, checkout saga, mock payment | **NEXT (TODO)** | `outbox_events` & `processed_events` baseline tables already migrated |
| **4** | Order lifecycle (`PENDING_STOCK`..`COMPLETED`/`CANCELLED`), auto-cancel/expiry/complete (`Clock`), per-order refund | **TODO** | Use conditional status SQL updates + `Idempotency-Key` |
| **5** | Coupons (`PLATFORM`/`SHOP`, `PRODUCT`/`SHIPPING`, `scope`: `ALL`/`SHOP`/`MALL`, proportional allocation, preview endpoint) | **TODO** | Include `scope` column from start; concurrent usage limit safety |
| **6** | Subscription (`BRONZE`/`SILVER`/`GOLD`, monthly/annual, immediate prorated upgrade, next-term downgrade, monthly tier coupon quota) | **TODO** | Configurable prices & quotas |
| **7** | Apirat Mall (shop application, admin approval, `Mall` badge, `MALL` scope coupons) | **TODO** | Schema `scope` already planned in Phase 5 |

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
- Tailwind CSS `v4` (`@tailwindcss/postcss`, `src/styles.css` `@theme` tokens: `--color-brand-violet: #6d28d9`, `--color-brand-pink: #be185d`, `--color-surface-canvas: #faf8ff`).
  - Gradient applied **only** on top header, primary `ShopButtonComponent`, and storefront hero banner.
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

## Next Steps for Phase 3 Agent (Inventory, Cart, Checkout, Mock Payment)

1. **`inventory-service`**: consume `catalog.variant-created.v1` (create a zero-stock row per variant; carries `variantId`, `productId`, `shopId`, `sellerKeycloakSub`), seller stock endpoints under `/api/v1/seller/inventory/**`, all-or-nothing reservations with release, safe under concurrency.
2. **`order-service`**: multi-shop cart, checkout saga with compensation, one payment split into one order per shop, flat shipping fee per shop, server-side prices, `Idempotency-Key`. It needs current price, SKU, option values, sellable state and shop fee by variant id: catalog has no by-variant endpoint yet, so add one under `/internal/**` (already blocked at the gateway).
3. **`mock-payment-service`**: charge with forced `SUCCESS` / `FAILURE` / `TIMEOUT`, idempotent.
4. **`frontend`**: enable the disabled "เพิ่มลงตะกร้า" button in `product-detail.page.ts`, cart and checkout pages, stock column in the seller editor.
