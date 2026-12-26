import { Coupon } from '../../core/api/api.models';
import { describeCoupon } from './coupon-text';

const COUPON: Coupon = {
  id: 'c1',
  code: 'SAVE',
  issuer: 'PLATFORM',
  scope: 'ALL',
  type: 'SHIPPING',
  discountKind: 'FIXED',
  discountValue: 20,
  minSpend: 0,
  maxDiscount: null,
  minTier: null,
  startsAt: null,
  perCustomerLimit: null,
  expiresAt: '2027-01-01T00:00:00Z',
};

describe('describeCoupon', () => {
  it('names only the terms that apply', () => {
    expect(describeCoupon(COUPON)).toBe('ลดค่าส่ง ฿20.00');
    expect(
      describeCoupon({
        ...COUPON,
        type: 'PRODUCT',
        discountKind: 'PERCENT',
        discountValue: 10,
        maxDiscount: 100,
        minSpend: 500,
        scope: 'MALL',
        perCustomerLimit: 1,
      }),
    ).toBe('ลดค่าสินค้า 10% สูงสุด ฿100.00 · ขั้นต่ำ ฿500.00 · เฉพาะร้าน Apirat Mall · ใช้ได้คนละ 1 ครั้ง');
  });
});
