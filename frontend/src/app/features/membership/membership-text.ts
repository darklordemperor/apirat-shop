import { BillingPeriod, MemberTier, SubscriptionOffer } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';

export const TIER_NAMES: Readonly<Record<MemberTier, string>> = {
  BRONZE: 'Bronze',
  SILVER: 'Silver',
  GOLD: 'Gold',
};

export const PERIOD_NAMES: Readonly<Record<BillingPeriod, string>> = {
  MONTHLY: 'รายเดือน',
  ANNUAL: 'รายปี',
};

export function formatDate(value: string): string {
  return new Date(value).toLocaleDateString('th-TH', { dateStyle: 'medium' });
}

/** The label of the button that buys the offer. */
export function describeOffer(offer: SubscriptionOffer): string {
  const amount = formatPrice(offer.amount);
  switch (offer.kind) {
    case 'START':
      return `สมัคร${PERIOD_NAMES[offer.period]} ${amount}`;
    case 'UPGRADE':
      return `อัปเกรดทันที จ่ายส่วนต่าง ${amount}`;
    case 'NEXT_TERM':
      return `รอบถัดไป ${PERIOD_NAMES[offer.period]} ${amount}`;
  }
}
