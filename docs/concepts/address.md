# Could an address-book error create a second order?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

A buyer types an address and asks to remember it. The checkout already contains its delivery details before the separate address-book write.

```mermaid
flowchart TD
    A["Place with delivery details"] --> B["Try optional address save"]
    B --> C["Open placed checkout"]
```

## How it works

[confirm-order.page.ts · L356–369](../../frontend/src/app/features/cart/confirm-order.page.ts#L356-L369)

```typescript
const request = {
  variantIds: [...this.selected()],
  couponCodes: quote.appliedCoupons.map((coupon) => coupon.code),
  expectedTotal: quote.grandTotal,
  usePoints: this.usePoints(),
  gift: this.gift(),
  cashOnDelivery: payWith === 'CASH',
  recipientName,
  phone,
  address,
  postalCode,
  carriers: Object.fromEntries(quote.shops.map((shop) => [shop.shopId, shop.carrier])),
  apart: quote.shops.filter((shop) => shop.parcels?.apart).map((shop) => shop.shopId),
};
```

The placement request includes recipient, postal code and carrier choices. After placement the optional save can fail silently and navigation still uses the returned checkout ID.

[confirm-order.page.ts · L377–388](../../frontend/src/app/features/cart/confirm-order.page.ts#L377-L388)

```typescript
const placed = await this.api.placeCheckout(request, this.attempt.key);
if (!saved && this.saveAddress() && this.canSaveAddress()) {
  // The order is placed, so a failure here must not look like a failed order
  await this.api
    .saveAddress({ recipientName, phone, address, postalCode })
    .catch(() => undefined);
}
// Not in the address of the page: a link must never be able to pay
await this.router.navigate(['/checkout', placed.id], {
  state: { payWith: payWith === 'CASH' ? undefined : payWith },
  replaceUrl: true,
});
```

## Failure and limits

The next purchase may need manual address entry. Check the existing order first. Repeating checkout is unnecessary for an address-book failure.

## How to check

Compare saveAddress with ManageAddressesUseCase and the catch around this call. The address book has its own per-user cap.

Related · [Can the same units earn two bundle discounts?](bundles.md)

---

Previous · [Why is the total visible while confirmation is disabled?](preview.md) · Next · [Can the shop silently charge a higher price?](repricing.md)
