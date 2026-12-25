# Why can the shop ask me to sign in again before eight hours?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

Keycloak authenticates the buyer. The gateway acts as a backend for the frontend, keeping login state in Redis and giving the browser a session identifier.

```mermaid
flowchart TD
    A["Keycloak login"] --> B["Gateway session in Redis"]
    B --> C["Cookie on subsequent requests"]
```

## How it works

[GatewaySecurityConfiguration.java · L208–215](../../services/api-gateway/src/main/java/com/apirat/shop/gateway/config/GatewaySecurityConfiguration.java#L208-L215)

```java
CookieWebSessionIdResolver resolver = new CookieWebSessionIdResolver();
resolver.setCookieName("APIRAT_SESSION");
resolver.setCookieMaxAge(Duration.ofHours(8));
resolver.addCookieInitializer(builder -> builder
        .path("/")
        .httpOnly(true)
        .secure(cookieSecure)
        .sameSite("Lax"));
```

The authorization code flow uses PKCE. The cookie lasts eight hours, is HttpOnly and uses SameSite Lax. Secure defaults on and local HTTP turns it off. Server session timeout is 30 minutes. TokenRelay forwards authorization downstream.

[SharedSessionTest.java · L67–72](../../services/api-gateway/src/test/java/com/apirat/shop/gateway/SharedSessionTest.java#L67-L72)

```java
String cookie = logIn(first);
for (var gateway : List.of(first, second)) {
    assertThat(send(gateway, "/api/v1/auth/session", cookie).getBody())
            .contains("\"authenticated\":true", "SELLER");
    assertThat(send(gateway, "/api/v1/users/me", cookie).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);
```

## Failure and limits

Redis loss can end the session while the cookie remains. The shared-session test starts with simulated login state, so it cannot establish a real Keycloak round trip.

## How to check

Read [SharedSessionTest](../../services/api-gateway/src/test/java/com/apirat/shop/gateway/SharedSessionTest.java) through logout. Expect the second gateway to recognize the first login and lose access after logout.

Related · [Why do the menus change after loading?](browser-session.md)

---

Previous · [Why can a visitor open a product but not an internal lookup?](routing.md) · Next · [Why does saving a photo first make a GET request?](csrf.md)
