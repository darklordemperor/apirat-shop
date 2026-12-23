import { toDateTimeInput } from './format-date-time';
import { formatShipping } from './format-price';

const post = {
  carrier: 'THAILAND_POST',
  baseFee: 40,
  upcountryExtra: 0,
  remoteExtra: 0,
  extraKgFee: 0,
} as const;

describe('formats', () => {
  it('gives an input the local time that it turns back into the same moment', () => {
    const moment = '2026-12-24T02:30:00.000Z';
    expect(toDateTimeInput(moment)).toMatch(/^\d{4}-\d\d-\d\dT\d\d:\d\d$/);
    expect(new Date(toDateTimeInput(moment)).toISOString()).toBe(moment);
  });

  it('mentions free shipping only when it makes a difference', () => {
    expect(formatShipping({ shippingOptions: [post], freeShippingFrom: 500 })).toContain(
      '฿500.00 ส่งฟรี',
    );
    expect(formatShipping({ shippingOptions: [post], freeShippingFrom: null })).toBe(
      'ค่าจัดส่ง ฿40.00',
    );
    const further = { ...post, upcountryExtra: 10 };
    expect(formatShipping({ shippingOptions: [further], freeShippingFrom: null })).toBe(
      'ค่าจัดส่งเริ่มต้น ฿40.00',
    );
    expect(
      formatShipping({ shippingOptions: [{ ...post, baseFee: 0 }], freeShippingFrom: 500 }),
    ).toBe('ค่าจัดส่ง ฿0.00');
  });
});
