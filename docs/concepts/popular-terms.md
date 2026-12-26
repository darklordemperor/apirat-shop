# When does a private search become a popular suggestion?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A repeat search by one customer should not fill the shared suggestions. The shop counts distinct signed-in customers and keeps recent personal searches separately.

```mermaid
flowchart TD
    A["Signed-in exact match"] --> B["Distinct customer count"]
    B --> C["Popular list"]
```

## How it works

[PopularSearchesUseCase.java · L17–25](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/PopularSearchesUseCase.java#L17-L25)

```java
private static final ZoneId ZONE = ZoneId.of("Asia/Bangkok");
private static final int DAYS = 7;
/** Admins look at them less often. */
private static final int DAYS_MISSED = 30;

private static final int MIN_LENGTH = 2;
private static final int MAX_LENGTH = 50;
private static final int MIN_CUSTOMERS = 3;
private static final int SHOWN = 6;
```

The service uses Bangkok dates, a seven-day window and a threshold of three customers. The query ranks shared terms and limits the list to six.

[JdbcSearchTerms.java · L77–85](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcSearchTerms.java#L77-L85)

```java
public List<String> findPopular(int customers, int limit) {
    return jdbcClient
            .sql("""
                    SELECT term FROM search_terms
                    GROUP BY term
                    HAVING count(DISTINCT customer_keycloak_sub) >= :customers
                    ORDER BY count(DISTINCT customer_keycloak_sub) DESC, term
                    LIMIT :limit
                    """)
```

## Failure and limits

A search matching only by similarity does not qualify. The browser ignores a failed count submission so discovery can continue with incomplete statistics.

## How to check

Read findsSomething and the authentication check in the search box. Verify that three searches from one subject still count once in SQL.

Related · [Why can a search find a similar spelling?](catalog-query.md)

---

Previous · [How does catalog avoid counting a large result on every page?](count-cache.md) · Next · [Will my comparison follow me to another computer?](comparison.md)
