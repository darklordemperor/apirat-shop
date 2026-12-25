# Why can a search find a similar spelling?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A buyer sees no direct matches. Public search can try a second query for eligible longer words and label the result approximate.

```mermaid
flowchart TD
    A["Direct search"] --> B["Empty public result with long words"]
    B --> C["Similarity search"]
```

## How it works

[JdbcProductSearch.java · L50–57](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcProductSearch.java#L50-L57)

```java
public Page search(Criteria criteria) {
    Page found = search(criteria, false);
    return found.totalItems() == 0
                    && criteria.publicOnly()
                    && !longWords(criteria.text()).isEmpty()
            ? search(criteria, true)
            : found;
}
```

The fallback depends on the first count. Public sorting puts stock first and uses ID to break ties. Limit and offset come from page size and page number.

[JdbcProductSearch.java · L84–94](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcProductSearch.java#L84-L94)

```java
String orderBy = (criteria.publicOnly() ? "in_stock DESC, " : "")
        + switch (criteria.sort()) {
            case RELEVANCE -> "relevance DESC, listed_at DESC, id";
            case NEWEST -> "listed_at DESC, id";
            case PRICE_ASC -> "min_price ASC, id";
            case PRICE_DESC -> "min_price DESC, id";
            case SALE_ENDS -> "sale_ends_at, id";
        };
params.put("limit", criteria.size());
params.put("offset", (long) criteria.page() * criteria.size());
String listedAt = criteria.wishedBy() == null ? "p.created_at" : "w.added_at";
```

## Failure and limits

A large public count can be cached for a minute. Offset pages can shift as prices and stock change. A stable tie breaker cannot freeze a live catalog.

## How to check

Inspect countPublic and the V4 catalog indexes. Compare an exact term, a miss with a long word and a short miss. Only eligible misses try similarity.

Related · [When does a private search become a popular suggestion?](popular-terms.md)

---

Previous · [Does every keystroke ask the server?](search-input.md) · Next · [How does catalog avoid counting a large result on every page?](count-cache.md)
