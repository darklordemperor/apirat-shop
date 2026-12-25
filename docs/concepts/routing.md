# Why can a visitor open a product but not an internal lookup?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

An address can open a public shop page or a private workspace. Angular loads the component on demand and the gateway checks the HTTP request separately.

```mermaid
flowchart TD
    A["Browser route"] --> B["Role guard"]
    B --> C["Lazy component"]
```

## How it works

[app.routes.ts · L44–54](../../frontend/src/app/app.routes.ts#L44-L54)

```typescript
  path: 'cart',
  title: $localize`ตะกร้าสินค้า`,
  canActivate: [requireRole('CUSTOMER')],
  loadComponent: () => import('./features/cart/cart.page').then((m) => m.CartPageComponent),
},
{
  path: 'checkout',
  title: $localize`ยืนยันคำสั่งซื้อ`,
  canActivate: [requireRole('CUSTOMER')],
  loadComponent: () =>
    import('./features/cart/confirm-order.page').then((m) => m.ConfirmOrderPageComponent),
```

The cart and confirmation routes ask for CUSTOMER. The gateway returns 401 for missing authentication on protected requests and denies internal paths. Domain services make their own role and ownership decisions.

[GatewaySecurityConfiguration.java · L91–97](../../services/api-gateway/src/main/java/com/apirat/shop/gateway/config/GatewaySecurityConfiguration.java#L91-L97)

```java
.exceptionHandling(exceptions ->
        exceptions.authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)))
.authorizeExchange(exchanges -> exchanges
        .pathMatchers("/internal/**")
        .denyAll()
        .pathMatchers(
                // These exist only on the management port, which stays inside
```

## Failure and limits

A hidden menu cannot protect a service port. Keep direct service access inside the intended network and check service matchers too.

## How to check

Compare the checkout route with [role.guard.ts](../../frontend/src/app/core/auth/role.guard.ts) and OrderSecurityConfiguration. Expect a navigation redirect in Angular and HTTP authorization in the service.

Related · [How does checkout get live prices without a shared database?](internal-http.md)

---

Previous · [Where does the payment clock come from?](wiring.md) · Next · [Why can the shop ask me to sign in again before eight hours?](sessions.md)
