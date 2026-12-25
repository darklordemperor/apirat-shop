# How do two simultaneous purchases share one balance?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A customer has enough simulated money for one of two purchases. The ledger locks the customer account before deciding whether to debit it.

```mermaid
flowchart TD
    A["Lock customer account"] --> B["Check available balance"]
    B --> C["Save balance and entry"]
```

## How it works

[WalletLedger.java · L31–38](../../services/mock-payment-service/src/main/java/com/apirat/shop/payment/application/usecase/WalletLedger.java#L31-L38)

```java
boolean takeFromCustomer(String customerSub, UUID referenceId, BigDecimal amount, Instant now) {
    WalletAccount locked = wallets.lock(customerSub, WalletKind.CUSTOMER, now);
    if (locked.balance().compareTo(amount) < 0) {
        return false;
    }
    add(locked, WalletEntryKind.PAYMENT, referenceId, amount.negate(), null, now);
    return true;
}
```

The balance check runs on a locked account. The save pairs the updated amount with an entry containing the resulting balance and a reference. Seller balances have their own kind.

[WalletLedger.java · L46–51](../../services/mock-payment-service/src/main/java/com/apirat/shop/payment/application/usecase/WalletLedger.java#L46-L51)

```java
        Instant now
) {
    WalletAccount changed = locked.add(amount);
    wallets.save(changed, new WalletEntry(kind, amount, changed.balance(), commission, referenceId, now));
    return changed;
}
```

## Failure and limits

Insufficient money leaves an ordinary checkout payment open. A wallet-funded refund returns to the wallet. The ledger represents simulated funds only.

## How to check

Compare the simultaneous payment and immutable entry tests in [WalletIntegrationTest](../../services/mock-payment-service/src/test/java/com/apirat/shop/payment/WalletIntegrationTest.java). Check the resulting balance and entry count together.

Related · [Why is a cancelled order still waiting for a refund?](refunds.md)

---

Previous · [When does an unfinished purchase disappear?](expiry.md) · Next · [What if the buyer cancels just as the seller ships?](shipment-race.md)
