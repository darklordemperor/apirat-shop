# How does catalog avoid counting a large result on every page?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A shopper moves from page one to two. The same filters usually need the same count even though the returned products differ.

```mermaid
flowchart TD
    A["Public filters"] --> B["Bounded count probe"]
    B --> C["Reuse large total"]
```

## How it works

[JdbcProductSearch.java · L134–140](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcProductSearch.java#L134-L140)

```java
Map<String, Object> params = new HashMap<>();
String filter = buildFilter(criteria, approximate, params);
String relevance = approximate ? similarity(criteria.text(), params) : relevance(criteria, params);

long total = criteria.publicOnly()
        ? countPublic(new Counted(criteria.withoutPage(), approximate), filter, params)
        : count(filter, params);
```

Public count keys exclude page position. A bounded probe handles at most 1,000 matches directly. Larger results use a shared computation per key with a one-minute lifetime.

[JdbcProductSearch.java · L167–192](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcProductSearch.java#L167-L192)

```java
private long countPublic(Counted search, String filter, Map<String, Object> params) {
    Total kept = largeTotals.get(search);
    if (kept != null && kept.until().isAfter(clock.instant())) {
        return kept.items();
    }
    long upToLarge = jdbcClient
            .sql("SELECT count(*) FROM (SELECT 1 " + filter + " LIMIT " + (LARGE + 1) + ") found")
            .params(params)
            .query(Long.class)
            .single();
    if (upToLarge <= LARGE) {
        return upToLarge;
    }
    if (largeTotals.size() >= MAX_LARGE_TOTALS) {
        largeTotals.clear();
    }
    // Whoever asks for the same meanwhile waits for this answer
    return largeTotals
            .compute(
                    search,
                    (key, other) -> other != null && other.until().isAfter(clock.instant())
                            ? other
                            : new Total(
                                    count(filter, params), clock.instant().plus(KEEP_LARGE_TOTALS)))
            .items();
}
```

## Failure and limits

Clearing the map at 1,000 keys can make many queries expensive again. This cache belongs to one process and does not reserve any inventory.

## How to check

Compare the public branch with the ordinary count query. Check the clock test inside compute as well as the first lookup. Concurrent misses can still run the probe.

Related · [Will my comparison follow me to another computer?](comparison.md)

---

Previous · [Why can a search find a similar spelling?](catalog-query.md) · Next · [When does a private search become a popular suggestion?](popular-terms.md)
