import { Cart, CartItem } from '../../core/api/api.models';

export interface CartTotals {
  readonly merchandise: number;
  readonly shipping: number;
  readonly grand: number;
}

export function isBuyable(item: CartItem): boolean {
  return item.sellable && item.available >= item.quantity;
}

export function buyableIds(cart: Cart, deselected: ReadonlySet<string>): string[] {
  return cart.shops
    .flatMap((shop) => shop.items)
    .filter((item) => isBuyable(item) && !deselected.has(item.variantId))
    .map((item) => item.variantId);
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
    const items = shop.items.filter((item) => selected.has(item.variantId));
    if (items.length > 0) {
      merchandise += items.reduce((sum, item) => sum + toSatang(item.lineTotal), 0);
      shipping += toSatang(shop.shippingFee);
    }
  }
  return {
    merchandise: merchandise / 100,
    shipping: shipping / 100,
    grand: (merchandise + shipping) / 100,
  };
}

function toSatang(baht: number): number {
  return Math.round(baht * 100);
}
