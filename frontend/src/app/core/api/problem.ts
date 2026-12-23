import { HttpErrorResponse } from '@angular/common/http';

interface ProblemDetail {
  readonly type?: string;
  readonly errors?: Readonly<Record<string, string>>;
}

/** By the last part of the ProblemDetail `type`. The `detail` is English and meant for developers. */
const BY_CODE: Readonly<Record<string, string>> = {
  'seller-blocked': 'บัญชีผู้ขายนี้ถูกระงับ',
  'user-blocked': 'บัญชีนี้ถูกระงับ กรุณาติดต่อผู้ดูแลระบบ',
  'identity-provider-unavailable': 'ระบบบัญชีผู้ใช้ไม่พร้อมใช้งาน ยังไม่มีการบันทึก กรุณาลองใหม่',
  'downstream-unavailable': 'ระบบบางส่วนไม่พร้อมใช้งานชั่วคราว กรุณาลองใหม่',
  'key-reused': 'รายการนี้ถูกส่งไปแล้วด้วยข้อมูลอื่น กรุณาโหลดหน้าใหม่แล้วลองอีกครั้ง',
  // Shopping
  'price-changed': 'ราคาหรือส่วนลดเปลี่ยนไปแล้ว กรุณาตรวจสอบตะกร้าอีกครั้ง',
  'cart-changed': 'สินค้าบางรายการไม่อยู่ในตะกร้าแล้ว กรุณาโหลดตะกร้าใหม่',
  'items-unavailable': 'สินค้าบางรายการเลิกขายแล้ว กรุณาตรวจสอบตะกร้าอีกครั้ง',
  'not-purchased': 'รีวิวได้เฉพาะสินค้าที่ซื้อและยืนยันรับแล้ว',
  'wishlist-full': 'รายการโปรดเต็มแล้ว (200 รายการ) กรุณานำบางรายการออกก่อน',
  'cart-full': 'ตะกร้าเต็มแล้ว กรุณาลบสินค้าบางรายการก่อน',
  'coupon-unavailable': 'คูปองที่เลือกใช้ไม่ได้แล้ว กรุณาตรวจสอบตะกร้าอีกครั้ง',
  'member-coupons-used-up': 'ใช้คูปองสมาชิกของเดือนนี้ครบแล้ว กรุณาตรวจสอบตะกร้าอีกครั้ง',
  'checkout-paid': 'รายการนี้ชำระเงินแล้ว กรุณายกเลิกที่หน้าคำสั่งซื้อแทน',
  'payment-decided': 'รายการชำระเงินนี้มีผลไปแล้ว',
  'payment-expired': 'หมดเวลาชำระเงินแล้ว',
  'wallet-insufficient': 'เงินในกระเป๋าไม่พอ ยังไม่มีการหักเงิน',
  'already-refunded': 'คำสั่งซื้อนี้คืนเงินไปแล้ว',
  'order-status-changed': 'สถานะคำสั่งซื้อเปลี่ยนไปแล้ว กรุณาโหลดหน้าใหม่',
  'plan-unavailable': 'ซื้อแพ็กเกจนี้ในตอนนี้ไม่ได้',
  'address-book-full': 'บันทึกที่อยู่ครบ 10 แห่งแล้ว กรุณาลบที่อยู่เก่าก่อน',
  // Shops
  'already-applied': 'มีใบสมัครที่รอตรวจหรืออนุมัติแล้ว',
  'product-changed': 'มีคนแก้ไขสินค้านี้ไปก่อนแล้ว กรุณาโหลดหน้าใหม่แล้วแก้อีกครั้ง',
  'mall-name-fixed': 'ร้านใน Apirat Mall เปลี่ยนชื่อไม่ได้',
  'sku-taken': 'SKU นี้ใช้กับสินค้าอื่นในร้านแล้ว',
  'sku-duplicate': 'SKU ของแต่ละตัวเลือกต้องไม่ซ้ำกัน',
  'options-duplicate': 'ชื่อหรือค่าของตัวเลือกต้องไม่ซ้ำกัน',
  'price-invalid': 'ราคาต้องมากกว่า 0 และมีทศนิยมไม่เกิน 2 ตำแหน่ง',
  'sale-invalid': 'ราคาลดต้องต่ำกว่าราคาปกติ มีอย่างน้อย 1 แบบ และเวลาสิ้นสุดต้องอยู่หลังเวลาเริ่ม',
  'product-invalid': 'ข้อมูลตัวเลือกสินค้าไม่ครบหรือไม่ถูกต้อง',
  'category-missing': 'กรุณาเลือกหมวดหมู่',
  'picture-too-large': 'รูปต้องมีขนาดไม่เกิน 1 MB',
  'pictures-full': 'รูปเพิ่มเติมครบจำนวนแล้ว กรุณาลบบางรูปก่อน',
  'picture-type': 'รูปต้องเป็นไฟล์ JPEG, PNG หรือ WebP',
  'stock-changed': 'สต็อกเปลี่ยนไปแล้วระหว่างที่แก้ไข กรุณาโหลดหน้าใหม่',
  'stock-reserved': 'จำนวนต้องไม่น้อยกว่าที่ถูกจองไว้ในคำสั่งซื้อ',
  'coupon-code-taken': 'รหัสคูปองนี้มีคนใช้แล้ว',
  // Administration
  'already-reviewed': 'ใบสมัครนี้ถูกตรวจไปแล้ว กรุณาโหลดหน้าใหม่',
  'seller-is-blocked': 'เจ้าของร้านนี้ถูกระงับอยู่',
  'applicant-blocked': 'บัญชีของผู้สมัครถูกระงับอยู่',
  'admin-not-blockable': 'ระงับบัญชีผู้ดูแลระบบไม่ได้',
  'category-slug-taken': 'มีหมวดหมู่ที่ใช้ชื่อในลิงก์นี้แล้ว',
  'categories-changed': 'รายการหมวดหมู่เปลี่ยนไปแล้ว กรุณาลองใหม่',
  'dead-letter-decided': 'ไม่พบเหตุการณ์นี้ หรือมีคนจัดการไปแล้ว',
  'dead-letter-expired': 'เหตุการณ์นี้เก่าเกินกว่าจะส่งซ้ำได้อย่างปลอดภัย ทำได้เพียงทิ้ง',
};

const BY_STATUS: Readonly<Record<number, string>> = {
  0: 'เชื่อมต่อระบบไม่ได้ กรุณาลองใหม่อีกครั้ง',
  400: 'ข้อมูลที่ส่งไม่ถูกต้อง กรุณาตรวจสอบอีกครั้ง',
  401: 'เซสชันหมดอายุ กรุณาเข้าสู่ระบบใหม่',
  403: 'ไม่มีสิทธิ์ทำรายการนี้',
  404: 'ไม่พบข้อมูลนี้ อาจถูกลบหรือปิดขายไปแล้ว',
  409: 'ข้อมูลเปลี่ยนไปแล้ว กรุณาโหลดหน้าใหม่แล้วลองอีกครั้ง',
  413: 'ไฟล์ใหญ่เกินไป',
  429: 'ส่งคำขอถี่เกินไป กรุณารอสักครู่',
  502: 'เชื่อมต่อระบบไม่ได้ กรุณาลองใหม่อีกครั้ง',
  503: 'ระบบไม่พร้อมใช้งานชั่วคราว กรุณาลองใหม่',
  504: 'เชื่อมต่อระบบไม่ได้ กรุณาลองใหม่อีกครั้ง',
};

const FIELDS: Readonly<Record<string, string>> = {
  shopName: 'ชื่อร้าน',
  name: 'ชื่อ',
  description: 'รายละเอียด',
  phone: 'เบอร์โทร',
  pickupAddress: 'ที่อยู่รับสินค้า',
  recipientName: 'ชื่อผู้รับ',
  address: 'ที่อยู่',
  categoryId: 'หมวดหมู่',
  sku: 'SKU',
  slug: 'ชื่อในลิงก์',
  moveProductsTo: 'หมวดหมู่ที่จะย้ายสินค้าไป',
  price: 'ราคา',
  optionGroups: 'ตัวเลือก',
  optionValues: 'ตัวเลือก',
  values: 'ค่าของตัวเลือก',
  variants: 'รายการตัวเลือก',
  shippingFee: 'ค่าส่ง',
  freeShippingFrom: 'ยอดส่งฟรี',
  salePrice: 'ราคาลด',
  startsAt: 'เวลาเริ่ม',
  endsAt: 'เวลาสิ้นสุด',
  onHand: 'จำนวนสต็อก',
  quantity: 'จำนวน',
  code: 'รหัสคูปอง',
  couponCodes: 'คูปอง',
  discountValue: 'ส่วนลด',
  maxDiscount: 'ส่วนลดสูงสุด',
  minSpend: 'ยอดขั้นต่ำ',
  expiresAt: 'วันหมดอายุ',
  usageLimit: 'จำนวนสิทธิ์',
  statement: 'เหตุผลที่สมัคร',
  reason: 'เหตุผล',
  amount: 'จำนวนเงิน',
  carrier: 'บริษัทขนส่ง',
  trackingNumber: 'เลขพัสดุ',
  trackingNumberGiven: 'เลขพัสดุ',
};

/** Turns a backend ProblemDetail response into one message for the user. */
export function problemMessage(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return 'เกิดข้อผิดพลาดที่ไม่คาดคิด กรุณาลองใหม่';
  }
  const problem = error.error as ProblemDetail | null;
  const byCode = BY_CODE[problem?.type?.split('/').at(-1) ?? ''];
  if (byCode) {
    return byCode;
  }
  const fields = Object.keys(problem?.errors ?? {}).map(fieldName);
  if (fields.length > 0) {
    return `กรุณาตรวจสอบ: ${[...new Set(fields)].join(', ')}`;
  }
  return BY_STATUS[error.status] ?? `คำขอไม่สำเร็จ (${error.status})`;
}

/** `product.variants[0].price` is about the price. */
function fieldName(path: string): string {
  const name = path
    .replace(/\[\d*\]/g, '')
    .split('.')
    .at(-1)!;
  return FIELDS[name] ?? name;
}
