const BAHT = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export function formatPrice(amount: number): string {
  return `฿${BAHT.format(amount)}`;
}

/** The flat fee of a shop and from which amount it is waived. */
export function formatShipping(shop: {
  readonly shippingFee: number;
  readonly freeShippingFrom: number | null;
}): string {
  const fee = `ค่าจัดส่ง ${formatPrice(shop.shippingFee)}`;
  return shop.freeShippingFrom && shop.shippingFee > 0
    ? `${fee} · ซื้อครบ ${formatPrice(shop.freeShippingFrom)} ส่งฟรี`
    : fee;
}

export function formatPriceRange(min: number, max: number): string {
  return min === max ? formatPrice(min) : `${formatPrice(min)} – ${formatPrice(max)}`;
}
