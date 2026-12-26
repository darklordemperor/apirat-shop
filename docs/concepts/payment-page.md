# Can opening a shared checkout link spend money?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

The confirmation screen passes a payment choice during navigation. A URL by itself contains only the checkout ID.

```mermaid
flowchart TD
    A["Navigation choice"] --> B["Consume once when payable"]
    B --> C["Reload until terminal state"]
```

## How it works

[confirm-order.page.ts · L384–388](../../frontend/src/app/features/cart/confirm-order.page.ts#L384-L388)

```typescript
// Not in the address of the page: a link must never be able to pay
await this.router.navigate(['/checkout', placed.id], {
  state: { payWith: payWith === 'CASH' ? undefined : payWith },
  replaceUrl: true,
});
```

Once payment is allowed the component clears the choice before invoking pay. It polls faster while waiting for stock or a decision and cleans up its timer on change.

[checkout.page.ts · L164–176](../../frontend/src/app/features/checkout/checkout.page.ts#L164-L176)

```typescript
  const { status } = this.checkout.value();
  if (status === 'PENDING_PAYMENT' && this.payWith) {
    const choice = this.payWith;
    this.payWith = undefined;
    void untracked(() => this.pay(choice)).finally(() => this.payingAsPlanned.set(false));
  }
  if (status !== 'PENDING_STOCK' && status !== 'PENDING_PAYMENT') {
    return;
  }
  const fast = status === 'PENDING_STOCK' || this.awaitingResult();
  const timer = setTimeout(() => this.checkout.reload(), fast ? FAST_POLL_MS : SLOW_POLL_MS);
  onCleanup(() => clearTimeout(timer));
});
```

## Failure and limits

A reload may need a manual payment choice. Polling ends outside pending states. For a failed read inspect the checkout again before assuming payment failed.

## How to check

Trace the payWith assignment and the early return when the resource lacks a value. Compare opening the URL directly with arriving from confirmation.

Related · [When does an unfinished purchase disappear?](expiry.md)

---

Previous · [Why does reserving an item differ from moving it out of stock?](stock-history.md) · Next · [When is a purchase paid if the courier takes the money?](cash-on-delivery.md)
