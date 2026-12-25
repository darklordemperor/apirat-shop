# Why is the total visible while confirmation is disabled?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

Selecting a different carrier or coupon starts a new quote. The page can retain the previous amount while waiting for a reliable replacement.

```mermaid
flowchart TD
    A["Selection changes"] --> B["Preview pending"]
    B --> C["Current quote enables confirmation"]
```

## How it works

[checkout-quote.ts · L11–21](../../frontend/src/app/features/cart/checkout-quote.ts#L11-L21)

```typescript
const preview = resource({
  params: () => request(),
  loader: ({ params }) => api.previewCheckout(params),
});
/** The latest answer, also while the next one is on its way, so the page does not jump. */
const quote = linkedSignal<CheckoutPreview | undefined, CheckoutPreview | undefined>({
  source: () => (preview.hasValue() ? preview.value() : undefined),
  computation: (latest, previous) => latest ?? (request() ? previous?.value : undefined),
});
const awaiting = computed(() => preview.isLoading() || preview.error() !== undefined || !quote());
return { preview, quote: quote.asReadonly(), awaiting };
```

A reactive resource requests preview when parameters change. The linked signal keeps the last quote and awaiting includes errors. The endpoint prices the selection for the current subject.

[CheckoutController.java · L76–87](../../services/order-service/src/main/java/com/apirat/shop/order/presentation/CheckoutController.java#L76-L87)

```java
@PostMapping("/api/v1/checkout/preview")
public PreviewResponse preview(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PreviewRequest request) {
    return PreviewResponse.from(checkouts.preview(
            jwt.getSubject(),
            request.variantIds(),
            orNone(request.couponCodes()),
            Boolean.TRUE.equals(request.usePoints()),
            wish(request.postalCode(), request.carriers(), request.apart())));
}

/**
 * Reads only: the coupons that this customer can use for the selection, the biggest discount first. The coupons
```

## Failure and limits

A visible number can be stale. Empty selection clears it. Placement checks the expected total again to catch changes since preview.

## How to check

Inspect the request and awaiting checks in [confirm-order.page.ts](../../frontend/src/app/features/cart/confirm-order.page.ts). Compare an empty selection with a pending refresh and a failed response.

Related · [Why does preview offer a different coupon?](coupons.md)

---

Previous · [Does saving an item hold it for me?](cart.md) · Next · [Could an address-book error create a second order?](address.md)
