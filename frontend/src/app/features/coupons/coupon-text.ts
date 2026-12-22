import { Coupon, CouponRejection } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';

export const COUPON_REJECTION_LABELS: Readonly<Record<CouponRejection, string>> = {
  NOT_FOUND: 'ไม่พบคูปองนี้',
  INACTIVE: 'คูปองนี้ปิดใช้งานแล้ว',
  NOT_STARTED: 'คูปองนี้ยังไม่เริ่มใช้งาน',
  EXPIRED: 'คูปองหมดอายุแล้ว',
  USED_UP: 'คูปองถูกใช้ครบจำนวนแล้ว',
  CUSTOMER_LIMIT: 'คุณใช้คูปองนี้ครบจำนวนครั้งต่อคนแล้ว',
  OTHER_SHOP: 'ใช้ได้เมื่อสั่งสินค้าจากร้านที่ออกคูปองเพียงร้านเดียว',
  MALL_ONLY: 'ใช้ได้กับสินค้าจากร้าน Apirat Mall เท่านั้น',
  TIER_REQUIRED: 'ระดับสมาชิกของคุณยังใช้คูปองนี้ไม่ได้',
  QUOTA_USED_UP: 'ใช้คูปองสมาชิกครบโควตาของเดือนนี้แล้ว',
  MIN_SPEND: 'ยอดสินค้ายังไม่ถึงขั้นต่ำ',
  NOTHING_TO_DISCOUNT: 'ไม่มียอดที่คูปองนี้ลดให้ได้',
  SAME_TYPE: 'ใช้คูปองประเภทเดียวกันได้ครั้งละ 1 ใบ',
  OTHER_ISSUER: 'ใช้คูปองร้านร่วมกับคูปองแพลตฟอร์มไม่ได้',
};

/** For example "ลดค่าสินค้า 10% สูงสุด ฿100.00 · ขั้นต่ำ ฿500.00". */
export function describeCoupon(coupon: Coupon): string {
  const amount =
    coupon.discountKind === 'PERCENT'
      ? `${coupon.discountValue}%`
      : formatPrice(coupon.discountValue);
  const parts = [`${coupon.type === 'PRODUCT' ? 'ลดค่าสินค้า' : 'ลดค่าส่ง'} ${amount}`];
  if (coupon.maxDiscount !== null) {
    parts[0] += ` สูงสุด ${formatPrice(coupon.maxDiscount)}`;
  }
  if (coupon.minSpend > 0) {
    parts.push(`ขั้นต่ำ ${formatPrice(coupon.minSpend)}`);
  }
  if (coupon.scope === 'MALL') {
    parts.push('เฉพาะร้าน Apirat Mall');
  }
  if (coupon.minTier !== null) {
    parts.push(`สมาชิก ${coupon.minTier} ขึ้นไป`);
  }
  if (coupon.perCustomerLimit !== null) {
    parts.push(`ใช้ได้คนละ ${coupon.perCustomerLimit} ครั้ง`);
  }
  return parts.join(' · ');
}
