import { BillingPeriod, MemberTier, SubscriptionOffer } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { LOCALE } from '../../core/language';

export const TIER_NAMES: Readonly<Record<MemberTier, string>> = {
  BRONZE: 'Bronze',
  SILVER: 'Silver',
  GOLD: 'Gold',
};

export const PERIOD_NAMES: Readonly<Record<BillingPeriod, string>> = {
  MONTHLY: $localize`รายเดือน`,
  ANNUAL: $localize`รายปี`,
};

export function formatDate(value: string): string {
  return new Date(value).toLocaleDateString(LOCALE, { dateStyle: 'medium' });
}

/** The label of the button that buys the offer. */
export function describeOffer(offer: SubscriptionOffer): string {
  const amount = formatPrice(offer.amount);
  switch (offer.kind) {
    case 'START':
      return $localize`สมัคร${PERIOD_NAMES[offer.period]} ${amount}`;
    case 'UPGRADE':
      return $localize`อัปเกรดทันที จ่ายส่วนต่าง ${amount}`;
    case 'NEXT_TERM':
      return $localize`รอบถัดไป ${PERIOD_NAMES[offer.period]} ${amount}`;
  }
}
