# A purchase across two shops

Mali wants a bag from one seller and two mugs from another. She wants to pay once and still be able to return a damaged mug. Arun runs the mug shop. Both people and all amounts below are fictional.

[README](../README.md) · [Start the shop](../README.md#quick-start-windows-powershell) · [Guide index](#guide-index)

## From a product link to the cart

1. Mali opens a [product page](../frontend/src/app/features/storefront/product-detail.page.ts). Express can serve a [cached page](concepts/page-cache.md) without waiting for her identity. Angular hydrates it, then [loads her session](concepts/browser-session.md). A recent sale or inventory change may not be visible yet.
2. She signs in through [Keycloak and the gateway](concepts/sessions.md). The shop keeps the session in Redis. Angular asks for a [CSRF token](concepts/csrf.md) before writes. A failed session read can make her appear signed out. Recheck login before reconstructing a cart.
3. She picks a variant. [ShopApi](../frontend/src/app/core/api/shop-api.ts#L189-L204) sends `POST /api/v1/cart/items` with a variant ID and quantity. Order service owns cart rows by customer. [Saving for later](concepts/cart.md) moves an intention between lists. Neither list holds a unit of stock.
4. On [the cart screen](../frontend/src/app/features/cart/cart.page.ts#L240-L246) she selects goods by shop and proceeds to confirmation. Selection IDs and coupon codes travel in query parameters. [The confirmation screen](../frontend/src/app/features/cart/confirm-order.page.ts#L356-L388) adds the address, carriers, optional split and points. The selected payment method stays out of the URL.

[![Public server rendering, private route checks, quote requests and checkout polling](architecture/frontend-architecture.svg)](architecture/frontend-architecture.svg)

## One payment across two shops

Suppose the bag costs ฿600 and two mugs cost ฿200 each. Standard shipping is ฿40 per shop. A platform product coupon takes 10% off all eligible goods, with no binding cap in this example. No points, bundles or pre-orders apply.

| Order | Goods | Coupon | Shipping | Buyer pays |
| --- | ---: | ---: | ---: | ---: |
| Bag | ฿600 | −฿60 | ฿40 | ฿580 |
| Mugs | ฿400 | −฿40 | ฿40 | ฿400 |
| **One charge** | **฿1,000** | **−฿100** | **฿80** | **฿980** |

1. **Estimate.** [Preview](concepts/preview.md) calls `POST /api/v1/checkout/preview`. A shop-specific coupon can drop out when another shop joins. Mali reviews the [replacement](concepts/coupons.md). [Bundles](concepts/bundles.md) reduce product amounts before shipping thresholds and coupons. [Points](concepts/points.md) apply after product discounts.
2. **Agree.** The [controller](../services/order-service/src/main/java/com/apirat/shop/order/presentation/CheckoutController.java#L68-L75) accepts a validated request with `expectedTotal` and an `Idempotency-Key` of 8–128 characters. The JWT identifies the buyer. [Placement](../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L209-L271) fetches live prices and checks the exact offer. A changed amount stops placement. Retrying the same intent with the same key can recover the original checkout.
3. **Save.** The order transaction inserts one checkout, orders and [line snapshots](concepts/snapshots.md), takes limited benefits and queues the [status event](../shared-contracts/src/test/resources/contracts/events/order.checkout-status-changed.v1.json). HTTP 202 means accepted. Inventory has yet to confirm. [Separate pre-order shipments](concepts/preorders.md) can produce two orders even within a single shop.
4. **Reserve.** Inventory [locks the selected variants](concepts/stock-locks.md) and sends one [decision](../shared-contracts/src/test/resources/contracts/events/inventory.reservation-decided.v1.json). Only acceptance removes purchased cart lines and starts the payment window. The [payment page](../frontend/src/app/features/checkout/checkout.page.ts#L158-L177) polls every second during the stock wait or while awaiting a payment result, otherwise every ten seconds while pending.
5. **Pay.** [ShopApi.pay](../frontend/src/app/core/api/shop-api.ts#L278-L296) posts to `/api/v1/payments/{checkoutId}/charge-wallet` or `/charge` under that checkout. The payment row can arrive slightly later than the payment screen. Only a 404 takes this client retry path, up to five retries one second apart with the same key. A [payment decision](../shared-contracts/src/test/resources/contracts/events/payment.decided.v1.json) advances the checkout. Inventory commits held units after learning it is paid.

[![Successful checkout across order, inventory and mock payment services with cancellation alternatives](architecture/checkout-sequence.svg)](architecture/checkout-sequence.svg)

| What Mali sees | What persisted | What to check next |
| --- | --- | --- |
| Price or coupon conflict | No new checkout from this rejected request | Refresh the [quote](concepts/repricing.md) and review the revised offer. |
| No response after confirmation | The commit may have succeeded | Read order history before creating another [attempt](concepts/idempotency.md). |
| Sold out or no stock reply | Rejection or the five-minute stock deadline leads to cancellation. Cart lines remain. | Check the reservation decision and event delay. |
| Payment processing | A simulated timeout records an attempt without a decision. | Inspect current status. A new [simulation](concepts/mock-charge.md) needs a new key while payable. |
| Payment declined or expired | Cancellation restores lines and requests release. | Allow the [15-minute deadline scan](concepts/expiry.md) and consumers to run. Late success cannot reopen the order. |
| One paid parcel cancelled | Only that order needs its own reversal. | Check [refund status](concepts/refunds.md) separately. The shared coupon depends on all siblings. |

For a reproducible comparison use [CheckoutIntegrationTest](../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java) for the multi-shop, conflict and late-event cases and [InventoryServiceIntegrationTest](../services/inventory-service/src/test/java/com/apirat/shop/inventory/InventoryServiceIntegrationTest.java) for concurrent holds. Each exercises a service boundary. Read the [test scope](concepts/test-strategy.md) before interpreting the results as a complete purchase.

## Arun opens the shop

Arun submits `POST /api/v1/seller-applications` from the seller application page. An [admin decision](../frontend/src/app/core/api/admin-api.ts#L16-L23) leads to a role change and an approval event. [Shop creation](concepts/seller-approval.md) can lag the decision. If the menu still shows only customer tools, refresh the login and check the catalog consumer before applying again.

He adds mugs through [SellerApi](../frontend/src/app/core/api/seller-api.ts#L78-L84) or [CSV import](concepts/catalog-import.md). Catalog validates [option groups](concepts/variants.md) and emits new variant events. Inventory opens separate rows. Arun sets the count through [the inventory request](../frontend/src/app/core/api/seller-api.ts#L185-L189), sending the previous count so a stale form cannot overwrite a sale. A product edit has its own [version check](concepts/product-versions.md). After a conflict he should reload both the listing and the stock panel.

A [staff invitation](concepts/staff.md) grants only selected duties after acceptance and propagation. An order packer can ship without seeing the sales report. For evidence compare [ShopStaffAccessTest](../services/order-service/src/test/java/com/apirat/shop/order/ShopStaffAccessTest.java) and [seller onboarding](../services/user-service/src/test/java/com/apirat/shop/user/SellerOnboardingIntegrationTest.java).

## Delivery and returns

Arun opens the paid order and [submits the shipment](../frontend/src/app/core/api/seller-api.ts#L263-L265) to `POST /api/v1/seller/orders/{id}/ship`. The chosen carrier must match. A concurrent cancellation can win the [conditional update](concepts/shipment-race.md). Reload the order on conflict. A [parcel scan](concepts/parcels.md) communicates progress independently of the order state.

| Decision | Order result | Financial effect |
| --- | --- | --- |
| Mali confirms delivery | [The page](../frontend/src/app/features/checkout/orders.page.ts#L516-L520) posts completion and opens the review route. | Completion awards eligible points and triggers [seller settlement](concepts/settlement.md). |
| One mug is damaged | While shipped, Mali submits selected units through [the return form API](../frontend/src/app/core/api/shop-api.ts#L333-L348). | If accepted, the refund is ฿180 in this example. The buyer keeps one discounted mug and pays the original shipping. The remainder completes. |
| The size does not fit | While shipped, Mali asks for [another variant](concepts/returns.md#another-size-instead-of-the-money) at the same price. | None. Inventory reserves the new unit before Arun can accept. |
| Arun accepts everything back | The order becomes RETURNED. | Refund includes shipping. [Restocking](concepts/returns.md) requires a separate decision about resale. |
| Arun refuses | RETURN_DISPUTED waits for an admin. | A decision can authorize a refund or complete the sale. |
| Nobody responds | The [order clock](concepts/order-clocks.md) distinguishes seven days without shipment, confirmation or a return response. | Respectively cancel and refund, complete, or accept the return. |

The [return event](../shared-contracts/src/test/resources/contracts/events/order.order-returned.v1.json) and eventual refund status are separate. Mali can check her [wallet](concepts/wallet.md), then see completion-dependent [review eligibility](concepts/reviews.md) once catalog catches up. For a completed purchase she can request a [simulated invoice](concepts/tax-invoices.md). Compare partial-return assertions in [CouponIntegrationTest](../services/order-service/src/test/java/com/apirat/shop/order/CouponIntegrationTest.java) with the credits in [WalletIntegrationTest](../services/mock-payment-service/src/test/java/com/apirat/shop/payment/WalletIntegrationTest.java).

## Follow the implementation

[![Controller and use case dependencies, JDBC wiring, outbox transaction and later listener](architecture/backend-architecture.svg)](architecture/backend-architecture.svg)

The local [transaction runner](concepts/transactions.md) binds a business write to its outbox. The [publisher](concepts/outbox.md) can deliver twice, so a [consumer marker](concepts/deduplication.md) and the expected state both matter. Check [event compatibility](concepts/event-contracts.md) before interpreting older records.

[![Selected local foreign keys for catalog, order, inventory and payment data](architecture/database-erd.svg)](architecture/database-erd.svg)

| Owner | Port | Flyway history | Authoritative records |
| --- | ---: | --- | --- |
| user_db | 8081 | [V1–V16](../services/user-service/src/main/resources/db/migration) | Accounts, applications, membership and inbox |
| catalog_db | 8082 | [V1–V43](../services/catalog-service/src/main/resources/db/migration) | Shops, listings, reviews, chat and product search |
| inventory_db | 8083 | [V1–V11](../services/inventory-service/src/main/resources/db/migration) | Item counts, reservations and movement history |
| order_db | 8084 | [V1–V36](../services/order-service/src/main/resources/db/migration) | Cart, checkout, orders, promotions, points and invoices |
| payment_db | 8085 | [V1–V11](../services/mock-payment-service/src/main/resources/db/migration) | Payments, refund attempts and wallet ledger |

A checkout ID in another database is a correlation key. Only local relationships have database-enforced foreign keys. [Later migrations](concepts/schema-history.md) supersede earlier checks. Keycloak owns its login database separately. The gateway uses Redis for sessions and request budgets.

## Investigate a stalled purchase

1. Use a synthetic order in a disposable environment. Record the stage and time. Inspect HTTP status and request ID without copying cookies, payloads or personal data.
2. With monitoring enabled, use the [order dashboard](../docker/grafana/dashboards/order.json) to choose a trace. Compare gateway duration with [outbox and listener spans](concepts/tracing.md). A fast 202 can precede a long stock wait.
3. Check [health panels](../docker/grafana/dashboards/health.json) and [alert rules](../docker/prometheus/alerts.yml). Look for `ServiceDown`, `OutboxStuck`, `DeadLettersWaiting` or `RefundsGivenUp`. Inspect the admin inbox without replaying messages. Check the [goals dashboard](../docker/grafana/dashboards/goals.json) for sustained impact.
4. At 03:30 Bangkok time by default, order service sends [expected results](../shared-contracts/src/test/resources/contracts/events/order.books.v1.json) to inventory and payment. Compare [admin books](../frontend/src/app/features/admin/admin-books.page.ts) with the latest check time. [Nightly reconciliation](concepts/books.md) reports discrepancies and leaves corrections to a separate decision.

## Review boundaries

**Implemented and verified** covers only the checks recorded in [progress](../progress.md). Other implementation descriptions trace this checkout. Browser, device and deployment examples describe expected behavior unless progress.md records that they were run.

**Configured or optional** includes [monitoring](../compose.yaml), [HA](../compose.ha.yaml), [production](../compose.production.yaml), off-browser push and cloud analysis. None of these files demonstrates a live production service. The [system map](architecture/system-overview.svg) shows the development topology.

**Known limitations** include simulated payments and tracking, local mail capture, asynchronous eligibility changes and same-host storage. Category deletion writes an admin action, while [category reordering](concepts/categories.md) has no corresponding append in that method. The [HA configuration](concepts/high-availability.md) can continue with a single writable database.

**Proposed improvements** are to test the audit expectation for category reordering, rehearse recovery on a separate host and measure time to restore and possible data loss. These require additional work and are outside this documentation change.

## Guide index

Start with [service layers](concepts/service-layers.md) or choose an area. Each guide links to its neighbors.

| Area | Guides in reading order |
| --- | --- |
| Boundaries and access | [Service layers](concepts/service-layers.md) · [Internal HTTP](concepts/internal-http.md) · [Wiring](concepts/wiring.md) · [Routing](concepts/routing.md) · [Sessions](concepts/sessions.md) · [CSRF](concepts/csrf.md) · [Login keys](concepts/login-keys.md) · [Account recovery](concepts/account-recovery.md) · [Seller approval](concepts/seller-approval.md) · [Staff](concepts/staff.md) · [Moderation](concepts/moderation.md) · [Account deletion](concepts/account-deletion.md) · [Rate limits](concepts/request-limits.md) |
| Storefront and catalog | [Rendering](concepts/rendering.md) · [Page cache](concepts/page-cache.md) · [Browser session](concepts/browser-session.md) · [Browser policy](concepts/browser-policy.md) · [Localization](concepts/localization.md) · [Accessible grid](concepts/accessible-grid.md) · [Search input](concepts/search-input.md) · [Catalog query](concepts/catalog-query.md) · [Count cache](concepts/count-cache.md) · [Popular terms](concepts/popular-terms.md) · [Comparison](concepts/comparison.md) · [Recommendations](concepts/recommendations.md) · [Saved interests](concepts/saved-interests.md) · [Variants](concepts/variants.md) · [Product versions](concepts/product-versions.md) · [Categories](concepts/categories.md) · [CSV import](concepts/catalog-import.md) · [Picture storage](concepts/picture-storage.md) · [Reviews](concepts/reviews.md) · [Questions](concepts/questions.md) · [Content reports](concepts/content-reports.md) · [Chat](concepts/chat.md) |
| Cart and pricing | [Cart](concepts/cart.md) · [Preview](concepts/preview.md) · [Address](concepts/address.md) · [Repricing](concepts/repricing.md) · [Bundles](concepts/bundles.md) · [Shipping](concepts/shipping.md) · [Preorders](concepts/preorders.md) · [Coupons](concepts/coupons.md) · [Coupon limits](concepts/coupon-limits.md) · [Flash sales](concepts/flash-sales.md) · [Points](concepts/points.md) |
| Order and payment | [Idempotency](concepts/idempotency.md) · [Checkout saga](concepts/saga.md) · [Stock locks](concepts/stock-locks.md) · [Stock history](concepts/stock-history.md) · [Payment page](concepts/payment-page.md) · [Cash on delivery](concepts/cash-on-delivery.md) · [Mock charge](concepts/mock-charge.md) · [Expiry](concepts/expiry.md) · [Wallet](concepts/wallet.md) · [Shipment race](concepts/shipment-race.md) · [Compensation](concepts/compensation.md) · [Order clocks](concepts/order-clocks.md) · [Parcels](concepts/parcels.md) · [Returns](concepts/returns.md) · [Refunds](concepts/refunds.md) · [Settlement](concepts/settlement.md) · [Tax invoices](concepts/tax-invoices.md) · [Sales](concepts/sales.md) · [Membership](concepts/membership.md) · [Renewal](concepts/renewal.md) |
| Persistence and events | [Schema history](concepts/schema-history.md) · [Snapshots](concepts/snapshots.md) · [Order pages](concepts/order-pages.md) · [Transactions](concepts/transactions.md) · [Outbox](concepts/outbox.md) · [Deduplication](concepts/deduplication.md) · [Retention](concepts/retention.md) · [Dead letters](concepts/dead-letters.md) · [Event contracts](concepts/event-contracts.md) · [Nightly reconciliation](concepts/books.md) |
| Delivery and diagnosis | [Live updates](concepts/live-updates.md) · [Notification inbox](concepts/inbox.md) · [Order email](concepts/order-email.md) · [Web Push](concepts/web-push.md) · [Errors](concepts/errors.md) · [Circuit breakers](concepts/circuit-breakers.md) · [Tracing](concepts/tracing.md) · [Browser health](concepts/browser-health.md) · [Service goals](concepts/service-goals.md) · [Incident triage](concepts/incident-triage.md) |
| Build and operations | [API contracts](concepts/api-contracts.md) · [Test strategy](concepts/test-strategy.md) · [Mutation tests](concepts/mutation-tests.md) · [CI and delivery](concepts/pipeline.md) · [Scanning](concepts/scanning.md) · [Load tests](concepts/load-tests.md) · [Containers](concepts/containers.md) · [Public edge](concepts/public-edge.md) · [Rolling updates](concepts/rolling-updates.md) · [High availability](concepts/high-availability.md) · [Backup](concepts/backup.md) |

[Return to README](../README.md)
