# How does checkout get live prices without a shared database?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

Order service has cart identifiers but catalog owns the offer. A synchronous request asks for all selected variants before placement.

```mermaid
flowchart TD
    A["Selected IDs"] --> B["Internal variant read"]
    B --> C["Price snapshot"]
```

## How it works

[RestCatalogClient.java · L26–38](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/client/RestCatalogClient.java#L26-L38)

```java
@Override
public List<VariantSnapshot> findVariants(Collection<UUID> variantIds) {
    try {
        return restClient
                .get()
                .uri(uri -> uri.path("/internal/v1/variants")
                        .queryParam("ids", variantIds)
                        .build())
                .retrieve()
                .body(VARIANTS);
    } catch (RestClientException ex) {
        throw unavailable(ex);
    }
```

The adapter passes IDs in one internal GET and decodes a typed list. The contract test checks the sample fields order service expects and the open-order response it promises.

[RestClientsTest.java · L64–69](../../services/order-service/src/test/java/com/apirat/shop/order/infrastructure/client/RestClientsTest.java#L64-L69)

```java
void theOtherServicesPromiseEverythingThatIsRead() {
    ContractSamples.assertReads("http/catalog-variants", VariantSnapshot[].class);
    ContractSamples.assertReads("http/user-membership", Membership.class);
    ContractSamples.assertReads("http/inventory-availability", RestInventoryClient.Availability[].class);
    ContractSamples.assertSends("http/order-open-count", InternalOrderController.CountResponse.class);
}
```

## Failure and limits

A REST error becomes a downstream availability failure. Missing or unsellable results are a separate business conflict. No cross-service lock holds the price after lookup.

## How to check

Read relaysUserTokenAndRequestIdToCatalog and compare the catalog-variants HTTP sample. The mock server checks request behavior separately from real networking.

Related · [Why can a visitor open a product but not an internal lookup?](routing.md)

---

Previous · [Who decides whether a checkout is valid?](service-layers.md) · Next · [Where does the payment clock come from?](wiring.md)
