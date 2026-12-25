# Can one bad CSV product stop a whole upload?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A seller uploads many variants. Rows are grouped into products, so a valid group can succeed while another returns a line-specific error.

```mermaid
flowchart TD
    A["Validate file"] --> B["Process each product"]
    B --> C["Counts and line errors"]
```

## How it works

[ProductCsvController.java · L77–82](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/presentation/csv/ProductCsvController.java#L77-L82)

```java
byte[] content = body.readNBytes(ProductCsv.MAX_BYTES + 1);
if (content.length > ProductCsv.MAX_BYTES) {
    throw new InvalidProductException("csv-too-large", "The file is larger than 2 MB");
}
// Without a shop there is no point in reporting every row
sellerCatalog.getShop(jwt.getSubject());
```

After the file size check, each parsed draft goes through validation and the seller import operation. The response collects successes and errors.

[ProductCsvController.java · L86–103](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/presentation/csv/ProductCsvController.java#L86-L103)

```java
for (Group group : ProductCsv.read(content)) {
    try {
        Parsed parsed = ProductCsv.parse(group, categoryIds);
        Optional<String> invalid = firstInvalidField(parsed.product());
        if (invalid.isPresent()) {
            errors.add(new ImportError(group.line(), group.name(), "field-invalid", invalid.get()));
            continue;
        }
        saved.merge(
                sellerCatalog.importProduct(
                        jwt.getSubject(), parsed.id(), parsed.product().toDraft(), parsed.openingStock()),
                1,
                Integer::sum);
    } catch (InvalidProductException ex) {
        errors.add(new ImportError(group.line(), group.name(), ex.code(), null));
    } catch (BusinessConflictException ex) {
        errors.add(new ImportError(group.line(), group.name(), ex.code(), null));
    } catch (ResourceNotFoundException ex) {
```

A subcategory is written as `Main > Sub`, or just `Sub` when no other category has that name. The file has no columns for details and the size chart; an import leaves both as they are.

## Failure and limits

A malformed file can fail before grouping. For partial success inspect the product IDs and SKUs before resubmitting. Missing products remain in place.

## How to check

Compare MAX_BYTES and MAX_ROWS in ProductCsv with the README table. Read [CsvTextTest](../../services/catalog-service/src/test/java/com/apirat/shop/catalog/presentation/csv/CsvTextTest.java) for quoting behavior. Avoid importing into a shared catalog.

Related · [Why can a paid buyer still be unable to review?](reviews.md)

---

Previous · [What happens to products if an admin removes a category?](categories.md) · Next · [Where do uploaded pictures live?](picture-storage.md)
