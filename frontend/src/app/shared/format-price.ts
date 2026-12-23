import { Shop } from '../core/api/api.models';
import { LOCALE } from '../core/language';

const BAHT = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export function formatPrice(amount: number): string {
  return `฿${BAHT.format(amount)}`;
}

/** The lowest fee of a shop and from which amount it is waived. Distance and weight can add to it. */
export function formatShipping({
  shippingOptions: options,
  freeShippingFrom,
}: Pick<Shop, 'shippingOptions' | 'freeShippingFrom'>): string {
  const lowest = Math.min(...options.map((option) => option.baseFee));
  const varies =
    options.length > 1 ||
    options.some((option) => option.upcountryExtra + option.remoteExtra + option.extraKgFee > 0);
  const fee = varies
    ? $localize`ค่าจัดส่งเริ่มต้น ${formatPrice(lowest)}`
    : $localize`ค่าจัดส่ง ${formatPrice(lowest)}`;
  return freeShippingFrom && options[0].baseFee > 0
    ? $localize`${fee} · ซื้อครบ ${formatPrice(freeShippingFrom)} ส่งฟรี`
    : fee;
}

export function formatPriceRange(min: number, max: number): string {
  return min === max ? formatPrice(min) : `${formatPrice(min)} – ${formatPrice(max)}`;
}

export function formatWeight(grams: number): string {
  return grams < 1000
    ? $localize`${grams} ก.`
    : $localize`${(grams / 1000).toLocaleString(LOCALE)} กก.`;
}
