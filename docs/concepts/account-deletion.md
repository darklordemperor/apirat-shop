# Why must a customer settle open business before leaving?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

Deleting a login while a refund is pending could strand the customer. The account flow checks orders, wallet balance and account type first.

```mermaid
flowchart TD
    A["Confirm name"] --> B["Check orders and balance"]
    B --> C["Publish erasure work"]
```

## How it works

[DeleteAccountUseCase.java · L52–62](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/DeleteAccountUseCase.java#L52-L62)

```java
if (!account.username().equalsIgnoreCase(typedUsername.strip())) {
    throw new BusinessConflictException(
            "username-does-not-match", "The username is not the one of the account");
}
if (openBusiness.countOpenOrders() > 0) {
    throw new BusinessConflictException("orders-still-open", "Some orders are not finished yet");
}
if (!giveUpBalance && openBusiness.walletBalance().signum() > 0) {
    throw new BusinessConflictException("wallet-not-empty", "There is still money in the wallet");
}
transactions.inTransaction(() -> {
```

The typed name confirms intent. A remaining balance needs explicit forfeiture. The local transaction queues deletion news and calls the identity provider. Other databases handle erasure independently.

[DeleteAccountUseCase.java · L65–80](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/DeleteAccountUseCase.java#L65-L80)

```java
if (identityProvider.isSeller(account.keycloakSub()) || identityProvider.isAdmin(account.keycloakSub())) {
    throw new BusinessConflictException(
            "account-has-duties", "Sellers and admins cannot delete an account");
}
Instant now = Instant.now(clock);
staff.leaveAll(account.keycloakSub(), now);
personalData.erase(account.keycloakSub());
outbox.append(
        AccountDeletedEvent.TOPIC,
        "user",
        account.id().toString(),
        now,
        new AccountDeletedEvent(account.id(), account.keycloakSub(), now));
// Last: it cannot be undone when something before it fails
identityProvider.deleteLogin(account.keycloakSub());
return null;
```

## Failure and limits

Deletion is distributed. Historic financial rows can remain and an unavailable consumer can delay removal of personal fields. A database rollback cannot undo a remote action.

## How to check

Read [AccountIntegrationTest](../../services/user-service/src/test/java/com/apirat/shop/user/AccountIntegrationTest.java) and the account-deleted listeners. Check the refusal for open business without invoking deletion.

Related · [Can someone pack parcels without seeing sales?](staff.md)

---

Previous · [What happens to orders when a seller is blocked?](moderation.md) · Next · [Why does a busy customer get 429 while another can browse?](request-limits.md)
