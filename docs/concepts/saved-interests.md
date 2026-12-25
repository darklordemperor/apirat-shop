# How does following a shop differ from saving an item?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A customer follows a seller for new products and saves an existing item to watch its price. Catalog keeps these as separate relationships.

```mermaid
flowchart TD
    A["Customer interest"] --> B["Store shop or product link"]
    B --> C["Filter catalog later"]
```

## How it works

[FollowShopsUseCase.java · L41–47](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/FollowShopsUseCase.java#L41-L47)

```java
public void follow(String customerKeycloakSub, UUID shopId) {
    catalog.getShop(shopId); // Not found when customers cannot see it
    if (followers.count(customerKeycloakSub) >= MAX_SHOPS) {
        throw new BusinessConflictException("following-full", "A customer follows at most " + MAX_SHOPS + " shops");
    }
    followers.add(customerKeycloakSub, shopId, Instant.now(clock));
}
```

The follow operation checks the shop count. Wishlist writes check product IDs and distinguish an existing entry. Both use a limit of 200.

[ManageWishlistUseCase.java · L37–44](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ManageWishlistUseCase.java#L37-L44)

```java
public void add(String customerKeycloakSub, UUID productId) {
    catalog.getProduct(productId.toString()); // Not found when customers cannot see it
    List<UUID> present = wishlist.findProductIds(customerKeycloakSub);
    if (present.size() >= MAX_ITEMS && !present.contains(productId)) {
        throw new BusinessConflictException("wishlist-full", "A wishlist holds at most " + MAX_ITEMS + " products");
    }
    wishlist.add(customerKeycloakSub, productId, Instant.now(clock));
}
```

## Failure and limits

A full list can reject another addition. Neither action reserves goods. A buyer still needs a live availability check at checkout.

## How to check

Compare MAX_SHOPS with MAX_ITEMS and read each list query. Expect shop filtering on one side and product membership on the other.

Related · [What happens to products if an admin removes a category?](categories.md)

---

Previous · [Why do related products appear together?](recommendations.md) · Next · [What makes two sizes separate things to buy?](variants.md)
