# Does saving an item hold it for me?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

Moving a cart line to the saved list keeps a buying intention. The buyer can bring it back with its quantity later.

```mermaid
flowchart TD
    A["Cart line"] --> B["Saved list"]
    B --> C["Return at current conditions"]
```

## How it works

[cart.page.ts · L258–269](../../frontend/src/app/features/cart/cart.page.ts#L258-L269)

```typescript
async saveForLater(item: CartItem): Promise<void> {
  await this.move(() => this.api.saveForLater(item.variantId));
}

async putBack(item: CartItem): Promise<void> {
  await this.move(() => this.api.putBackIntoCart(item.variantId));
}

async removeSaved(item: CartItem): Promise<void> {
  await this.run(() => this.api.removeSaved(item.variantId));
  this.saved.reload();
}
```

The UI sends the variant ID and refreshes the lists. Order service enforces a separate saved limit of 50 and checks that the line still exists.

[ManageCartUseCase.java · L108–117](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/ManageCartUseCase.java#L108-L117)

```java
public void saveForLater(String customerKeycloakSub, UUID variantId) {
    List<CartLine> saved = carts.findSaved(customerKeycloakSub);
    if (saved.size() >= CartLine.MAX_LINES && !contains(saved, variantId)) {
        throw new BusinessConflictException(
                "saved-full", "Only %d different items can be saved for later".formatted(CartLine.MAX_LINES));
    }
    if (!carts.saveForLater(customerKeycloakSub, variantId, Instant.now(clock))) {
        throw new ResourceNotFoundException("Item is not in the cart");
    }
}
```

## Failure and limits

A full cart may prevent putting it back. Stock and price can change while saved. An availability hint in the cart is separate from reservation.

## How to check

Read [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java) around anItemSavedForLater and aFullCartTakesNothingBack. Check the quantity after moving in both directions.

Related · [What happens after a customer flags a listing?](content-reports.md)

---

Previous · [Does reporting a conversation reveal later messages?](chat.md) · Next · [Why is the total visible while confirmation is disabled?](preview.md)
