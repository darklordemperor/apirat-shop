import { Cart, CartItem, CartShop } from '../../core/api/api.models';

export const EMPTY_CART: Cart = { shops: [] };

export function isBuyable(item: CartItem): boolean {
  return item.sellable && (item.available === null || item.available >= item.quantity);
}

/** Everything is selected at first, or only the items of `only`. `toggled` has the ones the customer changed. */
export function buyableIds(
  cart: Cart,
  toggled: ReadonlySet<string>,
  only: ReadonlySet<string> | null = null,
): string[] {
  return cart.shops
    .filter((shop) => shop.opensOn === null)
    .flatMap((shop) => shop.items)
    .filter(
      (item) =>
        isBuyable(item) &&
        (only === null || only.has(item.variantId)) !== toggled.has(item.variantId),
    )
    .map((item) => item.variantId);
}

/** How much more of this shop would make sending it free. Null when it is free already, or never. */
export function missingForFree(freeShippingFrom: number | null, subtotal: number): number | null {
  if (freeShippingFrom === null) {
    return null;
  }
  const missing = toSatang(freeShippingFrom) - toSatang(subtotal);
  return missing > 0 ? missing / 100 : null;
}

/**
 * The price of the selected lines, for as long as order-service has not answered. Sums in satang because adding baht as
 * floating point drifts.
 */
export function selectedMerchandise(cart: Cart, selected: ReadonlySet<string>): number {
  return cart.shops.reduce((sum, shop) => sum + merchandiseSatang(shop, selected), 0) / 100;
}

function merchandiseSatang(shop: CartShop, selected: ReadonlySet<string>): number {
  return shop.items
    .filter((item) => selected.has(item.variantId))
    .reduce((sum, item) => sum + toSatang(item.lineTotal), 0);
}

function toSatang(baht: number): number {
  return Math.round(baht * 100);
}
