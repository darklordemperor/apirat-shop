import { Cart, CartItem, CartShop } from '../../core/api/api.models';

export interface CartTotals {
  readonly merchandise: number;
  readonly shipping: number;
  readonly grand: number;
}

export function isBuyable(item: CartItem): boolean {
  return item.sellable && item.available >= item.quantity;
}

/** Everything is selected at first, or only the items of `only`. `toggled` has the ones the customer changed. */
export function buyableIds(
  cart: Cart,
  toggled: ReadonlySet<string>,
  only: ReadonlySet<string> | null = null,
): string[] {
  return cart.shops
    .flatMap((shop) => shop.items)
    .filter(
      (item) =>
        isBuyable(item) &&
        (only === null || only.has(item.variantId)) !== toggled.has(item.variantId),
    )
    .map((item) => item.variantId);
}

/** What one shop asks for sending the selected lines, and how much more would make it free. */
export function shopShipping(
  shop: CartShop,
  selected: ReadonlySet<string>,
): { readonly fee: number; readonly missing: number | null } {
  if (shop.freeShippingFrom === null || shop.shippingFee === 0) {
    return { fee: shop.shippingFee, missing: null };
  }
  const missing = toSatang(shop.freeShippingFrom) - merchandiseSatang(shop, selected);
  return missing > 0
    ? { fee: shop.shippingFee, missing: missing / 100 }
    : { fee: 0, missing: null };
}

/**
 * Totals of the selected lines: each shop's shipping fee counts once. Only for display and for the
 * server's price check; order-service computes the amount that is charged. Sums in satang because
 * adding baht as floating point drifts.
 */
export function selectedTotals(cart: Cart, selected: ReadonlySet<string>): CartTotals {
  let merchandise = 0;
  let shipping = 0;
  for (const shop of cart.shops) {
    if (shop.items.some((item) => selected.has(item.variantId))) {
      merchandise += merchandiseSatang(shop, selected);
      shipping += toSatang(shopShipping(shop, selected).fee);
    }
  }
  return {
    merchandise: merchandise / 100,
    shipping: shipping / 100,
    grand: (merchandise + shipping) / 100,
  };
}

function merchandiseSatang(shop: CartShop, selected: ReadonlySet<string>): number {
  return shop.items
    .filter((item) => selected.has(item.variantId))
    .reduce((sum, item) => sum + toSatang(item.lineTotal), 0);
}

function toSatang(baht: number): number {
  return Math.round(baht * 100);
}
