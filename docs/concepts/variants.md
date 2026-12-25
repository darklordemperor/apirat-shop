# What makes two sizes separate things to buy?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A shirt can appear once in search and have a distinct price and stock for each size. A variant represents a purchasable option combination.

```mermaid
flowchart TD
    A["Product draft"] --> B["Validate option groups"]
    B --> C["Price individual variants"]
```

## How it works

[ProductDraft.java · L28–31](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/domain/model/ProductDraft.java#L28-L31)

```java
public static final int MAX_WEIGHT_GRAMS = 100_000;
public static final int MAX_OPTION_GROUPS = 3;
public static final int MAX_VALUES_PER_GROUP = 20;
public static final int MAX_VARIANTS = 100;
```

The draft caps products at three option groups, twenty values per group and one hundred variants. Group names must be distinct and values cannot be blank.

[ProductDraft.java · L114–129](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/domain/model/ProductDraft.java#L114-L129)

```java
require(
        groups.size() <= MAX_OPTION_GROUPS,
        "product-invalid",
        "A product can have at most " + MAX_OPTION_GROUPS + " option groups");
require(
        allDistinct(groups.stream().map(OptionGroup::name).toList()),
        "options-duplicate",
        "Option group names must be unique");
for (OptionGroup group : groups) {
    require(!group.name().isEmpty(), "product-invalid", "Option group name must not be blank");
    require(
            !group.values().isEmpty() && group.values().size() <= MAX_VALUES_PER_GROUP,
            "product-invalid",
            "Option group '" + group.name() + "' must have 1 to " + MAX_VALUES_PER_GROUP + " values");
    require(
            group.values().stream().noneMatch(String::isEmpty),
```

## Failure and limits

Invalid combinations fail before the product can be offered. An accepted product still needs stock in inventory for the selected variant.

## How to check

Read [ProductTest](../../services/catalog-service/src/test/java/com/apirat/shop/catalog/domain/model/ProductTest.java) and the next variant checks in ProductDraft. Compare a default product with an option group containing duplicate values.

Related · [Why do related products appear together?](recommendations.md)

---

Previous · [How does following a shop differ from saving an item?](saved-interests.md) · Next · [What if two staff members edit the same product?](product-versions.md)
