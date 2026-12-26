# Apirat Shop — Handoff & Specification

Portfolio multi-vendor shop (Shopee-like), simulated money.
Project directory: `C:\projects\apirat-shop` (`com.apirat.shop`).

> **Confirmed Architectural Decisions (2026-12-22)**:
> All items marked `(proposed)` in the initial handoff were reviewed and **confirmed**:
> - **Project name / package / realm**: `apirat-shop` / `com.apirat.shop` / Keycloak realm `apirat-shop`.
> - **Persistence**: Confirmed Spring `JdbcClient` + Flyway (no JPA/Hibernate).
> - **Architecture**: Confirmed Clean Architecture (`domain` <- `application` <- `infrastructure` / `presentation`) inside each of the 5 domain microservices, enforced by `ArchUnit` (`api-gateway` is pure BFF/routing and exempt).
> - **Gateway BFF**: Confirmed `spring-cloud-starter-gateway-server-webflux` with OIDC Authorization Code + PKCE, `HttpOnly` + `SameSite=Lax` session cookie (`Secure=true` default, `Secure=false` on `local` HTTP profile), CSRF protection, `TokenRelay`, and `X-Request-Id` propagation.
> - **Blocked user / seller**: Confirmed blocked user cannot log in (disabled in Keycloak + rejected by `user-service`); blocked seller's products hidden via `user.blocked.v1` Kafka event.
> - **Order timeouts (Phase 4)**: Confirmed `PENDING_PAYMENT` expires after 15 minutes and releases stock; `SHIPPED` auto-completes (`COMPLETED`) after 7 days; `PAID` unchanged for 7 days auto-cancels and refunds. All time rules use injected `Clock`.
> - **Coupon fallback (Phase 5)**: Confirmed invalidating a `SHOP` coupon removes it, auto-applies the best eligible `PLATFORM` coupon, and returns removal reasons.
> - **Subscription changes (Phase 6)**: Confirmed upgrade applies immediately with prorated charge; downgrade applies next term.

## How to work on this repository
- Explain in Thai. Keep code identifiers, file paths and technical terms in English.
- Be concise. Use real code, not pseudocode. Mark additions with inline comments, not `+` prefixes.
- Read `progress.md` before starting a new phase, and update `progress.md` upon completing a phase so the next agent (`Antigravity`, `Claude Code`, `Codex`) can pick up cleanly.
- Give commands for PowerShell (`.\mvnw.cmd`, `npm.cmd`). Keep `mvnw` and `*.sh` LF via `.gitattributes`.
- Check version compatibility before adding dependencies.
- Before a commit: `.\mvnw.cmd spotless:apply` for Java, `npm.cmd run format` and `npm.cmd run lint` in `frontend/`. CI refuses anything else.
- A new alert needs a test in `alerts.test.yml` and a section in `docs/runbook.md`. If it only follows from another one, also a line under `inhibit_rules` in `alertmanager.yml`.

## Stack
- Backend: Java 21, Maven multi-module with `mvnw`, Spring Boot `4.2.1`, Spring Cloud `2026.0.1` (`spring-cloud-gateway` `5.1.1`), Keycloak `26.8.4`, Kafka `3.9.2` (KRaft), PostgreSQL `18-alpine`, Flyway, `springdoc-openapi` `3.3.0`.
- Persistence: Spring `JdbcClient`, no JPA.
- Architecture: microservices, Clean Architecture inside each domain service, enforced by ArchUnit `1.5.1`.
- Frontend: Angular `22.3.x`, Signals, lazy routes, role guards, SSR (`@angular/ssr`) for public product pages, Tailwind CSS `v4.3.x`.
- Tests: JUnit 5, Testcontainers, Vitest, Playwright.
- Infra: monorepo, Docker Compose. No Kubernetes or Eureka. Dev machine: Windows 11, i5-12400F, 48GB RAM, Docker Desktop (WSL2). Cap JVM heap per service (`-Xmx512m`).

## Services
| Service | Port | DB (`user`) | Owns |
|---|---:|---|---|
| `api-gateway` | `8080` | *(none; logins in Redis)* | OIDC login + PKCE, session cookie, CSRF, routing, token relay, rate limit |
| `user-service` | `8081` | `user_db` (`user_svc`) | profile, seller application, shop staff, admin user block, subscription, notifications, live updates, account deletion |
| `catalog-service` | `8082` | `catalog_db` (`catalog_svc`) | products, variants, sales, pre-orders, pictures (files in the S3 storage), categories, shipping options, holidays, block, search, wishlists, followed shops, recommendations, reviews, questions, reports, chat |
| `order-service` | `8084` | `order_db` (`order_svc`) | cart, coupons, checkout saga, orders, limits of flash sales, parcels, returns, points, tax invoices, sales summary |
| `inventory-service` | `8083` | `inventory_db` (`inventory_svc`) | stock per variant, reservations |
| `mock-payment-service` | `8085` | `payment_db` (`payment_svc`) | simulated charge and refund, wallets |

## Microservice rules
- One database per service (one PostgreSQL container, isolated DBs & DB roles). No cross-service `JOIN` or shared tables.
- Each service is built, tested and started on its own. `shared-contracts` holds contracts only, and `service-support` only technical plumbing (outbox, consumed events, dead letters, request ids, problem responses); neither has business logic. `log-export` sends the logs to Loki, also for the gateway, which cannot use `service-support`.
- Synchronous REST for queries needed to answer a request, with timeouts and a circuit breaker per service: when most requests to one fail, the others stop asking it for a while (`CircuitBreakerInterceptor`, in the gateway `CircuitBreakerFilter`). Refusals (4xx) do not count.
- Kafka events for state changes: transactional outbox (`outbox_events`), idempotent consumers (`processed_events`), dead-letter topic with replay by an admin (`dead_letters`).
- `shared-contracts/src/test/resources/contracts` has a sample of every event and of every internal answer (`events/`, `http/`). Whoever changes a field changes its sample, and keeps the old one in `events-old/`: old events are still in the outbox or in Kafka, and during an update both versions run.
- `openapi/` describes what every service answers. Whoever changes an API writes it again (`README.md`, step 2). `api.models.ts` of the website stays written by hand, because the services cannot say which fields may be empty; `api.check.ts` compares it.
- `order-service` owns what a checkout should have cost and used. Every night the other two compare it with what they did (`order.books.v1`). Differences are only reported, never corrected.
- During an update both versions of a service use the same database, so a migration has to suit the version before as well.
- The services check logins with the public keys of Keycloak and go on with the last ones for up to an hour while it does not answer (`LoginKeys`). Whatever the gateway asks Keycloak goes through `keycloakClient`, which gives up after a second and asks the other one.
- Checkout is a saga with compensation (release stock, refund).
- Propagate `X-Request-Id` across services. Traces (W3C `traceparent`) also cross the outbox and Kafka.
- Every decision of an admin about users, sellers, products, categories, reviews, returns or Mall shops goes to `admin_actions` in the same transaction (`AdminActionLog`); blocking and deleting need a reason.

## Theme and responsive UI
- Tailwind CSS v4 tokens in `frontend/src/styles.css`, named by role: `brand-primary` (wine `#881337`), `brand-accent` (peach `#fed7aa`), `danger` (red `#d11f1f`), surface `#fdf8f6`.
- `brand-primary` as a fill **only** on header, primary buttons and banners. No gradients.
- Every colour has a light and a dark value (`light-dark()`). The website follows the system until somebody presses the button in the header. `brand-primary` is for text and borders, `brand-fill` for areas with white text on them.
- `brand-accent` is a background only, with `brand-primary` text (Mall badge, discounts). `danger` is for errors and removing things, never for branding.
- Mobile-first. Product grid: 2 / 3 / 5 columns.
- Mobile: bottom navigation with `viewport-fit=cover` and `env(safe-area-inset-bottom)` for iOS.
- Desktop: top header for customers, sidebar for seller and admin.

## Languages
- Thai is the language of the code and of `/`; English is a second build at `/en/`. Templates mark texts with `i18n`, TypeScript with `$localize`.
- After changing a text run `npm run i18n` (in `frontend/`) and fill in the missing `<target>` in `src/locale/messages.en.xlf`. A build with a missing one fails.
- No Thai text inside an expression of a template. A label with a value is `ariaLabel="… {{ x }}" i18n-ariaLabel`. In `$localize`, a colon right after `${x}` is written `\:`.
- `npm start` shows Thai only.

## Domain specifications (Phases 2–7)
- **Roles**: `CUSTOMER` (default on registration), `SELLER` (customer applies with shop name, description, phone, pickup address -> admin approves; keeps customer abilities; manages own products/stock/shop coupons), `ADMIN` (seeded only; blocks/soft-deletes products and non-admin users, approves sellers, manages platform coupons).
- **Products**: Option groups (e.g., color, size) and variants (each has own price & stock). Product without options has one default variant. `order_items` snapshot name, options and unit price at checkout. A seller can hide a product for a while; that is separate from the block of an admin. A draft is a hidden product that was never on sale: it needs a name, a category, a SKU and a price, but no description. Drafts and hidden products can go on sale by themselves at a time within 180 days.
- **Prices and stock in one table**: `/seller/products/table`, 20 products a page. Every product and every variant is saved on its own; one that changed in the meantime is refused and stays marked.
- **Page of a shop**: Only the owner arranges it: a cover picture, up to 12 featured products, and up to 20 groups with 200 products each. Customers see only what is on sale.
- **Categories**: Two levels, changed by admins only. A main category also shows what is in the ones below. One with others below it can be neither deleted nor moved below another.
- **Details and size chart**: Optional, at most 20 details, and 8 measures for 20 sizes. In a request, `null` leaves them as they are and an empty one takes them away. CSV files do not contain them.
- **Filters**: Price, Mall, at least 3 or 4 stars, ready to ship (in stock, no pre-order, shop not on holiday) and options. All chosen options have to be on the same variant, and with "ready to ship" that variant has to be in stock. `products.buyer_count` counts customers whose order was completed; deleting a review or an account does not lower it.
- **Sale**: One period per product, with a lower price for at least one variant. Customers pay the sale price from `startsAt` until just before `endsAt`; the price of the moment of the checkout counts. Coupons apply on top of it. A sale can be limited to a number of units, together and per customer (Flash Sale); units of a cancelled order can be bought again.
- **Cart & checkout**: Multi-shop cart. One checkout = one payment, split into one order per shop, or two when pre-orders are sent apart. Shipping fee per shop, see below. All-or-nothing stock reservation. Server computes all prices (`BigDecimal` / `NUMERIC(19,2)`). `Idempotency-Key` on checkout, payment and refund. The cart only selects goods and coupons; `/checkout?items=&coupons=` confirms the order with address, carriers, points and payment method. The method is handed to `/checkout/:id` with the navigation, never in the address, so a link can never pay.
- **Shipping**: A shop offers at least one carrier; the first one is the usual one, and the customer may choose another. Fee = first kilogram + extra for the provinces or for islands and remote areas (by postal code) + every further kilogram started, by the weight of all products from this shop. From an amount the shop may set, the usual carrier is free; products count at their current price, before coupons.
- **Parcels**: Simulated. The steps are picked up, sorting centre, on the way to the customer, delivered. They tell people something but change no order.
- **Coupons**: `type`: `PRODUCT` | `SHIPPING`. Fixed or percent, min spend, max discount, optional start, expiry, usage limit, optional limit per customer. `issuer`: `PLATFORM` | `SHOP`. `scope`: `ALL` | `SHOP` | `MALL` (include `scope` in schema from start). `min_tier`: none | `BRONZE` | `SILVER` | `GOLD` (platform only). Max 1 `PRODUCT` + 1 `SHIPPING` per checkout, same issuer. `SHOP` coupons only for single-shop checkout matching owner. `POST /api/v1/checkout/preview`. `POST /api/v1/checkout/coupons` lists only what this customer can use for the selected goods (tier, monthly quota, limits, minimum, shop), by the same rules as placing. Proportional allocation across orders, last order takes rounding remainder. Usage limits hold under concurrency. **Collected coupons**: customers put up to 100 aside (`/coupons`) and hear a day before one of them expires. Collecting reserves nothing, and a coupon works without it.
- **Order lifecycle**: `PENDING_STOCK` -> `PENDING_PAYMENT` -> `PAID` -> `SHIPPED` -> `COMPLETED`, or `CANCELLED`. Seller marks `SHIPPED` with a carrier and tracking number (none when the shop delivers itself), customer confirms `COMPLETED`. Manual cancel is customer-only before `SHIPPED`. Conditional SQL updates on current status. Cancel releases/restores stock and refunds paid amount. Blocking a seller cancels and refunds everything not shipped yet. Coupons returned only when every order in checkout is cancelled and coupon not expired. With cash on delivery `PENDING_PAYMENT` is skipped.
- **Cash on delivery**: Up to ฿20,000 per checkout, not for gifts, and not after 2 parcels in 90 days that were not accepted (`app.checkout.cash`). Each order is paid when its parcel is delivered, or when the customer confirms, returns or exchanges it earlier. The seller cancels what came back (`/not-accepted`). Refunds go to the wallet. Shops cannot switch it off. See [the guide](docs/concepts/cash-on-delivery.md).
- **Returns**: Only while an order is `SHIPPED`, so before the customer confirms it or 7 days pass: the seller is not paid until then, and nothing has to be taken back. `RETURN_REQUESTED` -> seller accepts, or says nothing for 7 days: `RETURNED` with a full refund including shipping. Seller refuses: `RETURN_DISPUTED`, and an admin decides between `RETURNED` and `COMPLETED`. Until it is decided the customer can still confirm the order. A customer can return some of the units: then they get back what they paid for these after discounts, but no shipping, the order becomes `COMPLETED`, and the seller is paid for the rest. One return per order. After accepting it the seller says once how many units can be sold again; only those go back into stock. Coupons are not returned.
- **Exchanges**: Also only while `SHIPPED`. The customer gives back all units of one variant for another variant of the same product with the same current price. Inventory reserves the new units first. `EXCHANGE_REQUESTED` -> seller accepts within 7 days: `EXCHANGE_ACCEPTED` -> customer sends the units back, seller sends the new ones within 14 days: `SHIPPED` again. Refused or too late: also `SHIPPED`, and the customer can still ask for a refund. Once per order; again only after the wanted variant was sold out. The seller says whether the old units can be sold again.
- **Gifts**: A checkout can be a gift with a message of up to 300 characters. The seller prints it on the slip for the parcel (`/seller/orders/ship`), without prices when the customer wants that. Only the buyer sees the receipt.
- **Bundles**: A shop gives a percentage off when customers buy enough units of a product, or one of each product of a set (the dearest variants count). A unit belongs to at most one bundle; the one that saves most goes first. The shop pays for it: it lowers the price of the products before coupons, free shipping and commission are computed. Returning units pays back what was paid for them, also when the rest would not have been enough for the bundle.
- **Reviews**: 1 to 5 stars and an optional text, up to 4 pictures, one per customer and product, only after an order with it was `COMPLETED`, and never for one's own shop. Confirming that an order arrived leads to a page with one form for each of its products (`/orders/{id}/review`); the product page has the same form. Names are shortened before they are stored (`s***i`). When an admin deletes a review, the customer has to buy the product again to write a new one. The shop can answer each review once, in public, and change the answer. Signed-in customers can mark a review as helpful, not their own and not in their own shop; the most helpful ones come first. Readers can choose a number of stars, or only those with pictures. Who wrote none is reminded once, 3 days after the order was completed; one reminder per customer at a time.
- **Questions**: Everybody can read them on the product page once the shop has answered; before that only the one who asked. At most 3 without an answer per customer and product, and none about the own shop. Names are shortened. Staff who may answer the chat can answer.
- **Reports**: Customers can report a product, a review or a question, once each until it is decided. An admin finds nothing wrong, or removes it: a product is blocked (and can be unblocked), a review or question is deleted for good.
- **Pre-orders**: The shop sets the day from which it sends the product (at most 180 days ahead); how many it accepts is the stock. Customers pay when they order, and can cancel like any order. An order is sent in one go, so its latest day counts, and the 7 days to send it begin then. When the shop has a part of the goods now, the customer can have them first: they become an order of their own, and every parcel has its own shipping fee and its own chance of free shipping. Coupons, bundles and points are computed for both together and then split by price. Moving the day changes no order that exists. When the day has come it is a product like any other.
- **Shop holidays**: From one day until the day before the shop opens again, at most 90 days. Customers see the products but cannot order. Orders that are confirmed still have to be sent in time.
- **Points**: 1 point per ฿100 paid for products that the customer keeps, when the order is `COMPLETED`. 1 point = ฿1, for at most half of the products after coupons. They last 365 days; the ones that expire first are used first. Cancelling and returning gives used points back, valid for at least 30 days. The platform pays for them, never the shop.
- **Tax invoice**: Simulated, for a `COMPLETED` order, once and without changes. Numbers have no gaps per shop and year (`2026-000001`). Prices include 7% VAT. What was returned is not in the total. The owner of the shop sees all of a month, without the addresses, and downloads them as CSV (`/seller/tax-invoices`).
- **Popular searches**: Words that at least 3 different signed-in customers searched within 7 days and that find products. Searches of guests are not counted. The last 5 searches of a person stay in the browser until they log out.
- **Synonyms and searches in vain**: At `/admin/search` admins say which words mean the same (2 to 10 in a group, a word in one group only), and see what signed-in customers did not find in the last 30 days.
- **Banners**: Admins put wide pictures (3 to 1) with a link inside the shop on the home page (`/admin/banners`), with a start and an optional end. Up to 6 show; without any, the page greets with a text.
- **Product video**: One optional clip per product, MP4 or WebM up to 15 MB, in the storage of the pictures. It is checked by its first bytes and not converted.
- **Low stock**: The seller and the staff for products hear when a purchase leaves a variant with this many units or fewer: 5, unless the product has another number, at most once a day per product. 0 means only when it is sold out, and it can be switched off.
- **Sending many orders**: `/seller/orders/ship` shows the 50 most urgent paid orders. They are sent one after the other; one that fails stays with the reason.
- **Chat**: One conversation per customer and shop, always started by the customer. A message is a text up to 1,000 characters or a picture. Nobody can send more than 30 messages that the other side has not read. Either side can report a conversation; only then can admins read it, and they can close it. A blocked shop can read but not write. A shop keeps up to 20 saved answers; whoever may answer the chat can use and change them. **Automatic answer**: outside its opening hours and on holidays a shop can answer with one text, at most every 6 hours per conversation. Customers see how much a shop answers within a day and how fast it usually is, counted over 30 days from 5 questions on; automatic answers do not count.
- **Shop staff**: The owner invites an account by its username, and the person accepts. One shop per person, and owners cannot work for others. Permissions: products and stock, orders, chat and reviews, coupons, sales figures. Money, shipping, shop details and staff belong to the owner.
- **Following**: A customer can follow up to 200 shops. News comes at most once a day per shop and kind (new product, sale).
- **Products by file**: A seller can add and edit products with a CSV file (UTF-8, one row per variant). Every product is saved on its own, by the same rules as in the form. A product that is not in the file stays as it is.
- **Two-step login**: With an authenticator app, in Keycloak. Voluntary for customers and sellers; an admin can switch it off for one who lost the phone, but not for another admin.
- **Admins**: The gateway lets an admin use `/api/v1/admin/**` only with an authenticator app (`AdminLoginFilter` asks user-service; a passkey is not enough), and change something only within 30 minutes after a login. `/oauth2/authorization/keycloak?action=confirm` asks for the login again. The website shows what is missing. `admin1` of the realm has an app with a public secret, see `README.md`; production has no such account.
- **Overview for admins**: `/admin/overview` asks each service for its own numbers, so one that is down hides only its part.
- **Passkeys**: Voluntary, in Keycloak, instead of the password and the code. The password keeps working, so a passkey does not count as a second step. Switching off the second step of somebody deletes their passkeys too.
- **Saved for later**: Up to 50 products per customer, taken out of the cart and put back at any time. Nothing is reserved, and the price of today counts.
- **Comparing**: Up to 4 products side by side (`/compare`). The list is only in the browser and goes when the person logs out.
- **Deleting an account**: Customers do it themselves, not sellers or admins. Not while an order or refund is open; money in the wallet has to be given up. Name, addresses, chats, wishlist and notifications are erased. Orders, payments and reviews stay without a name.
- **Notifications**: In the app, kept for 90 days. A browser shows them while the website is closed when its user switched that on (`/notifications`), until they log out there. Customers get an email when an order is paid, sent and refunded; they can switch that off and choose the language. Nobody is told about what they did themselves. News about products on a wishlist (back in stock, cheaper) comes at most once a day per product and kind. A chat message is news only when no earlier one is unread.
- **Subscription**: Bronze (59/mo, 590/yr, Bronze tier, 2/mo), Silver (129/mo, 1,290/yr, Bronze+Silver, 4/mo), Gold (249/mo, 2,490/yr, all tiers, 8/mo). Configurable prices/quotas, 1 calendar month or 1 year, monthly quota reset without rollover. Renewal is off until the customer switches it on, and is paid from the wallet: they are told 7 days before the end, charged 3 days before it and at least 1 day after they were told, and never more than they were told. Without enough money it tries again every day, and gives up 2 days after the end.
- **Mock payment**: Own service supporting forced `SUCCESS`, `FAILURE`, `TIMEOUT` for checkout charge, per-order refund, and subscription payment. Refunds that failed are tried again by themselves.
- **Wallet**: Simulated money in `payment_db`; one account per customer and one per seller. Every change is a row in the append-only `wallet_entries`, and a balance is never negative. A payment from the wallet is always refunded to it; other payments go where the customer chooses. A seller is paid when an order is `COMPLETED`: products after the shop's own discount, minus 5%, plus shipping. The platform bears its own coupons. No transfers between users, no mixed payments, no real bank.
- **Apirat Mall**: Shop applies, admin approves -> `Mall` badge; `MALL` platform coupons discount only Mall shop items.

## Build order
1. Skeleton, Docker Compose, gateway, Keycloak, roles, CI *(Phase 1 — Completed)*
2. Seller application, catalog with variants *(Phase 2 — Completed)*
3. Inventory, multi-shop cart, checkout, mock payment *(Phase 3 — Completed)*
4. Order lifecycle, auto-cancel, refund *(Phase 4 — Completed)*
5. Coupons *(Phase 5 — Completed)*
6. Subscription *(Phase 6 — Completed)*
7. Apirat Mall *(Phase 7 — Completed)*
8. Hardening: monitoring, dead letters, uploads, end-to-end tests *(Phase 9 — Completed)*
