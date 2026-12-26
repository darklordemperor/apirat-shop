import { Coupon, CouponRejection } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';

export const COUPON_REJECTION_LABELS: Readonly<Record<CouponRejection, string>> = {
  NOT_FOUND: $localize`ไม่พบคูปองนี้`,
  INACTIVE: $localize`คูปองนี้ปิดใช้งานแล้ว`,
  NOT_STARTED: $localize`คูปองนี้ยังไม่เริ่มใช้งาน`,
  EXPIRED: $localize`คูปองหมดอายุแล้ว`,
  USED_UP: $localize`คูปองถูกใช้ครบจำนวนแล้ว`,
  CUSTOMER_LIMIT: $localize`คุณใช้คูปองนี้ครบจำนวนครั้งต่อคนแล้ว`,
  OTHER_SHOP: $localize`ใช้ได้เมื่อสั่งสินค้าจากร้านที่ออกคูปองเพียงร้านเดียว`,
  MALL_ONLY: $localize`ใช้ได้กับสินค้าจากร้าน Apirat Mall เท่านั้น`,
  TIER_REQUIRED: $localize`ระดับสมาชิกของคุณยังใช้คูปองนี้ไม่ได้`,
  QUOTA_USED_UP: $localize`ใช้คูปองสมาชิกครบโควตาของเดือนนี้แล้ว`,
  MIN_SPEND: $localize`ยอดสินค้ายังไม่ถึงขั้นต่ำ`,
  NOTHING_TO_DISCOUNT: $localize`ไม่มียอดที่คูปองนี้ลดให้ได้`,
  SAME_TYPE: $localize`ใช้คูปองประเภทเดียวกันได้ครั้งละ 1 ใบ`,
  OTHER_ISSUER: $localize`ใช้คูปองร้านร่วมกับคูปองแพลตฟอร์มไม่ได้`,
};

/** For example "ลดค่าสินค้า 10% สูงสุด ฿100.00 · ขั้นต่ำ ฿500.00". */
export function describeCoupon(coupon: Coupon): string {
  const amount =
    coupon.discountKind === 'PERCENT'
      ? `${coupon.discountValue}%`
      : formatPrice(coupon.discountValue);
  const parts = [
    `${coupon.type === 'PRODUCT' ? $localize`ลดค่าสินค้า` : $localize`ลดค่าส่ง`} ${amount}`,
  ];
  if (coupon.maxDiscount !== null) {
    parts[0] += $localize` สูงสุด ${formatPrice(coupon.maxDiscount)}`;
  }
  if (coupon.minSpend > 0) {
    parts.push($localize`ขั้นต่ำ ${formatPrice(coupon.minSpend)}`);
  }
  if (coupon.scope === 'MALL') {
    parts.push($localize`เฉพาะร้าน Apirat Mall`);
  }
  if (coupon.minTier !== null) {
    parts.push($localize`สมาชิก ${coupon.minTier} ขึ้นไป`);
  }
  if (coupon.perCustomerLimit !== null) {
    parts.push($localize`ใช้ได้คนละ ${coupon.perCustomerLimit} ครั้ง`);
  }
  return parts.join(' · ');
}
