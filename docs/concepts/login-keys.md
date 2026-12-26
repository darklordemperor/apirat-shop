# What if Keycloak goes offline during shopping?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

A service checks an existing signed login against public verification keys. It can reuse keys it already fetched during a short interruption.

```mermaid
flowchart TD
    A["Incoming JWT"] --> B["Cached verification keys"]
    B --> C["Check signature and claims"]
```

## How it works

[LoginKeys.java · L38–46](../../service-support/src/main/java/com/apirat/shop/support/security/LoginKeys.java#L38-L46)

```java
                CONNECT_TIMEOUT_MILLIS,
                READ_TIMEOUT_MILLIS,
                JWKSourceBuilder.DEFAULT_HTTP_SIZE_LIMIT))
.cache(readAgainAfter.toMillis(), WAIT_FOR_OTHERS_MILLIS)
.refreshAheadCache(false)
// A login with an unknown key makes it read them sooner, but not all the time
.rateLimited(readAgainAfter.dividedBy(10).toMillis())
.retrying(true)
.outageTolerant(longestOutage.toMillis())
```

The decoder caches keys, limits forced refreshes and bounds outage tolerance. The test substitutes a controllable key server for the provider.

[LoginKeysTest.java · L58–65](../../service-support/src/test/java/com/apirat/shop/support/security/LoginKeysTest.java#L58-L65)

```java
void loginsGoOnWhileKeycloakDoesNotAnswer() throws Exception {
    JwtDecoder decoder = decoder(Duration.ofMillis(20), Duration.ofHours(1));
    String token = tokenOf(key);
    assertEquals("somchai", decoder.decode(token).getSubject());
    assertEquals(1, asked.get());

    keycloak.stop(0);
    Thread.sleep(40);
```

## Failure and limits

A cold instance still needs keys. Cached keys cannot perform a new interactive login or extend an expired token.

## How to check

Read both [LoginKeysTest](../../service-support/src/test/java/com/apirat/shop/support/security/LoginKeysTest.java) methods. Compare the warm outage with the longest permitted reuse and distinguish test durations from service settings.

Related · [Why can the shop ask me to sign in again before eight hours?](sessions.md)

---

Previous · [Why does saving a photo first make a GET request?](csrf.md) · Next · [What does resetting the second step remove?](account-recovery.md)
