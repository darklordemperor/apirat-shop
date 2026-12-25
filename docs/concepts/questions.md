# Who sees a question before the shop answers?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A shopper asks about sizing. The product has an answered list, and the author can also retrieve their own waiting questions.

```mermaid
flowchart TD
    A["Ask about product"] --> B["Author waiting list"]
    B --> C["Public after answer"]
```

## How it works

[ProductQuestionsUseCase.java · L55–61](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ProductQuestionsUseCase.java#L55-L61)

```java
    catalog.getProduct(productId.toString());
    return questions.findAnswered(productId, Math.max(0, page), Math.clamp(size, 1, 50));
}

public List<Question> findWaiting(String customerKeycloakSub, UUID productId) {
    return questions.findWaiting(customerKeycloakSub, productId);
}
```

The two reads have different scopes. The write checks ownership and the number waiting for this customer and product before saving.

[ProductQuestionsUseCase.java · L64–77](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ProductQuestionsUseCase.java#L64-L77)

```java
ProductDetail product = catalog.getProduct(productId.toString());
if (product.shop().ownerKeycloakSub().equals(customerKeycloakSub)) {
    throw new BusinessConflictException("own-shop", "This is your own product");
}
if (questions.findWaiting(customerKeycloakSub, productId).size() >= MAX_WAITING) {
    throw new BusinessConflictException(
            "questions-waiting", "%d questions wait for an answer already".formatted(MAX_WAITING));
}
Instant now = Instant.now(clock);
transactions.inTransaction(() -> {
    questions.add(new Question(
            UUID.randomUUID(),
            productId,
            customerKeycloakSub,
```

## Failure and limits

The shop owner cannot ask about their own product. Three outstanding questions can block another until the shop answers.

## How to check

Compare the parameters of findAnswered and findWaiting. Confirm that only the waiting lookup needs the customer subject.

Related · [Where do uploaded pictures live?](picture-storage.md)

---

Previous · [Why can a paid buyer still be unable to review?](reviews.md) · Next · [What happens after a customer flags a listing?](content-reports.md)
