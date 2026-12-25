# What happens after a customer flags a listing?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A customer can flag a product, review or question. An administrator decides whether the report warrants removal.

```mermaid
flowchart TD
    A["Open report"] --> B["Admin decision"]
    B --> C["Dismiss or moderate target"]
```

## How it works

[ReportContentUseCase.java · L70–80](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ReportContentUseCase.java#L70-L80)

```java
    } else if (product.shop().ownerKeycloakSub().equals(reporterKeycloakSub)) {
        throw new BusinessConflictException("own-shop", "This is your own product");
    }
    if (reports.countBy(reporterKeycloakSub) >= MAX_OPEN) {
        throw new BusinessConflictException(
                "too-many-reports", "%d reports wait for a decision already".formatted(MAX_OPEN));
    }
    if (!reports.add(target, reporterKeycloakSub, complaint, Instant.now(clock))) {
        throw new BusinessConflictException("content-reported", "This is reported already");
    }
}
```

Submission checks limits and duplicates. The decision first claims the open report. Dismissal writes an audit entry. Removal delegates to the specific moderation action.

[ReportContentUseCase.java · L90–106](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ReportContentUseCase.java#L90-L106)

```java
if (!reports.decide(target, remove, now)) {
    throw new BusinessConflictException("already-reviewed", "The report was decided already");
}
if (!remove) {
    String name = catalog.getProduct(target.productId().toString())
            .product()
            .name();
    actions.append(
            admin, "CONTENT_REPORT_DISMISSED", new AdminActionLog.Target(target.id(), name), reason, now);
} else if (target.reviewId() != null) {
    reviewProduct.deleteAsAdmin(target.reviewId(), admin, reason);
} else if (target.questionId() != null) {
    productQuestions.deleteAsAdmin(target.questionId(), admin, reason);
} else {
    moderateProduct.setBlocked(target.productId(), true, admin, reason);
}
return null;
```

## Failure and limits

A product can be blocked while questions and reviews use deletion paths. A repeated administrative decision conflicts. Check the target type before assuming content can be restored.

## How to check

Read decide from top to bottom. Confirm that an already-reviewed target exits before any content change and that the product branch passes true to setBlocked.

Related · [Does saving an item hold it for me?](cart.md)

---

Previous · [Who sees a question before the shop answers?](questions.md) · Next · [Does reporting a conversation reveal later messages?](chat.md)
