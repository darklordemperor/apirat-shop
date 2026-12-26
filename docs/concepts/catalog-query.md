# Why can a search find a similar spelling?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A buyer sees no direct matches. Public search can try a second query for eligible longer words and label the result approximate.

```mermaid
flowchart TD
    A["Direct search"] --> B["Empty public result with long words"]
    B --> C["Similarity search"]
```

## How it works

[JdbcProductSearch.java · L67–74](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcProductSearch.java#L67-L74)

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

[JdbcProductSearch.java · L146–158](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcProductSearch.java#L146-L158)

```java
String orderBy = (criteria.publicOnly() ? "in_stock DESC, " : "")
        + switch (criteria.sort()) {
            case RELEVANCE -> "relevance DESC, listed_at DESC, id";
            case NEWEST -> "listed_at DESC, id";
            case PRICE_ASC -> "min_price ASC, id";
            case PRICE_DESC -> "min_price DESC, id";
            case BEST_SELLING -> "buyer_count DESC, id";
            case TOP_RATED -> "rating_score DESC, id";
            case SALE_ENDS -> "sale_ends_at, id";
        };
params.put("limit", criteria.size());
params.put("offset", (long) criteria.page() * criteria.size());
String listedAt = criteria.wishedBy() == null ? "p.created_at" : "w.added_at";
```

### Filters

`GET /api/v1/products` narrows a list by price, Mall, rating (`minStars`), goods that can be sent now (`ready`) and options (`option=Size:M`, repeated). Values of the same group are alternatives; different groups must all fit one variant, so a shirt with a red S and a blue M is no red M. `GET /api/v1/products/options` says what there is to choose from in the same search. It ignores the options chosen already, otherwise the other sizes would disappear after the first click.

The option filter asks twice: once by group and value, which has indexes and tells PostgreSQL how common the value is, and once for the variant. Highest rated counts as if every product had five more reviews of 3.5 stars, so one perfect review does not beat forty good ones. Best selling counts customers who kept the product, not units.

## Failure and limits

Together with "ready to ship", a chosen size has to be in stock itself. Inventory names the variants that can be bought in `inventory.product-stock-changed.v1`, and catalog keeps that in `product_variants.in_stock`. It arrives a moment late, so the last unit can be gone although the filter still shows it. The product page asks inventory directly.

A large public count can be cached for a minute. Offset pages can shift as prices and stock change. A stable tie breaker cannot freeze a live catalog.

## How to check

Inspect countPublic and the V4 catalog indexes. Compare an exact term, a miss with a long word and a short miss. Only eligible misses try similarity.

Related · [When does a private search become a popular suggestion?](popular-terms.md)

---

Previous · [Does every keystroke ask the server?](search-input.md) · Next · [How does catalog avoid counting a large result on every page?](count-cache.md)
