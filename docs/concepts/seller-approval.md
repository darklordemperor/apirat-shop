# When does an approved seller get a shop?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

An applicant needs both the ability to sell and a catalog record. These live in separate systems. Mall status is a further catalog decision.

```mermaid
flowchart TD
    A["Application approval"] --> B["Catalog shop"]
    B --> C["Separate Mall review"]
```

## How it works

[SellerApplicationUseCase.java · L86–96](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/SellerApplicationUseCase.java#L86-L96)

```java
return transactions.inTransaction(() -> {
    Instant now = Instant.now(clock);
    SellerApplication approved =
            review(applicationId, SellerApplicationStatus.APPROVED, null, reviewer, now);
    UserAccount applicant = requireApplicant(approved);
    if (applicant.blocked()) {
        throw new BusinessConflictException("applicant-blocked", "Applicant account is blocked");
    }

    outbox.append(
            SellerApprovedEvent.TOPIC,
```

User service reviews the application and records a seller event. Catalog consumes approval to create the shop. Mall approval updates the existing shop and enables Mall-specific eligibility.

[ManageMallUseCase.java · L67–75](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ManageMallUseCase.java#L67-L75)

```java
return transactions.inTransaction(() -> {
    Instant now = Instant.now(clock);
    MallApplication approved = decide(applicationId, MallApplicationStatus.PENDING,
            MallApplicationStatus.APPROVED, null, admin, now);
    if (shops.setMall(approved.shopId(), true, now).sellerBlocked()) {
        throw new BusinessConflictException("seller-is-blocked", "The seller of this shop is blocked");
    }
    return approved;
});
```

## Failure and limits

An old login may lack SELLER and a delayed event may leave the shop absent. Refresh the login and check event progress before repeating approval.

## How to check

Compare [SellerOnboardingIntegrationTest](../../services/user-service/src/test/java/com/apirat/shop/user/SellerOnboardingIntegrationTest.java) and [MallApplicationIntegrationTest](../../services/catalog-service/src/test/java/com/apirat/shop/catalog/MallApplicationIntegrationTest.java). Look for separate checks for blocked applicants and the shop badge.

Related · [What happens to orders when a seller is blocked?](moderation.md)

---

Previous · [What does resetting the second step remove?](account-recovery.md) · Next · [Can someone pack parcels without seeing sales?](staff.md)
