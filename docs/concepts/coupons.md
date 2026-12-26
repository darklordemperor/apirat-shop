# Why does preview offer a different coupon?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

A shop coupon can stop applying when the customer adds another seller. Preview can recommend an eligible platform replacement of the lost type.

```mermaid
flowchart TD
    A["Rejected shop coupon"] --> B["Preview platform alternative"]
    B --> C["Buyer confirms exact codes"]
```

## How it works

[CouponSelection.java · L52–64](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/CouponSelection.java#L52-L64)

```java
    }
    removed.add(new Removed(code, rejection.get()));
    if (coupon != null && coupon.issuer() == CouponIssuer.SHOP) {
        lostShopCoupons.add(coupon.type());
    }
}
List<Coupon> replacements =
        usable.stream().filter(coupon -> !usedUp.contains(coupon.id())).toList();
for (CouponType type : lostShopCoupons) {
    bestPlatformCoupon(type, replacements, applied, shops, benefits, now)
            .ifPresent(best -> applied.add(new Applied(best, best.discountFor(shops), true)));
}
return new CouponSelection(List.copyOf(applied), List.copyOf(removed));
```

Selection records removal reasons and looks for replacements. Placement passes an empty replacement list and refuses a removal. A product and shipping coupon must share an issuer.

[CheckoutUseCase.java · L230–238](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L230-L238)

```java
}
// Nothing is replaced here: the customer agreed to exactly these coupons
CheckoutPricing.Choice choice =
        pricing.choose(customerKeycloakSub, command.couponCodes(), List.of(), shops, now);
CouponSelection selection = choice.selection();
if (!selection.removed().isEmpty()) {
    throw CheckoutPricing.couponUnavailable(
            selection.removed().getFirst().code());
}
```

## Failure and limits

A previously offered discount may disappear before placement. Review the replacement and confirm again. A Mall restriction limits which shops contribute.

## How to check

Compare previewReplacesAShopCoupon with the place method. Expect an explicit replacement in preview and no silent substitution at placement.

Related · [Why can a buyer lose a sale even with stock left?](flash-sales.md)

---

Previous · [Why can one shop send two orders?](preorders.md) · Next · [Who gets the last coupon use?](coupon-limits.md)
