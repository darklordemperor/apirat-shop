import { HttpErrorResponse } from '@angular/common/http';

interface ProblemDetail {
  readonly type?: string;
  readonly errors?: Readonly<Record<string, string>>;
}

/** By the last part of the ProblemDetail `type`. The `detail` is English and meant for developers. */
const BY_CODE: Readonly<Record<string, string>> = {
  'seller-blocked': $localize`บัญชีผู้ขายนี้ถูกระงับ`,
  'user-blocked': $localize`บัญชีนี้ถูกระงับ กรุณาติดต่อผู้ดูแลระบบ`,
  'identity-provider-unavailable': $localize`ระบบบัญชีผู้ใช้ไม่พร้อมใช้งาน ยังไม่มีการบันทึก กรุณาลองใหม่`,
  'downstream-unavailable': $localize`ระบบบางส่วนไม่พร้อมใช้งานชั่วคราว กรุณาลองใหม่`,
  'key-reused': $localize`รายการนี้ถูกส่งไปแล้วด้วยข้อมูลอื่น กรุณาโหลดหน้าใหม่แล้วลองอีกครั้ง`,
  // Shopping
  'exchange-not-possible': $localize`เปลี่ยนได้เฉพาะแบบอื่นของสินค้าเดียวกันที่ราคาเท่ากันและยังขายอยู่`,
  'exchange-sold-out': $localize`แบบที่เลือกมีไม่พอ กรุณาเลือกแบบอื่นหรือขอคืนสินค้าแทน`,
  'exchange-used': $localize`คำสั่งซื้อหนึ่งเปลี่ยนสินค้าได้ครั้งเดียว ขอคืนสินค้าแทนได้`,
  'exchange-stock-pending': $localize`ระบบกำลังจองสินค้าชิ้นใหม่ กรุณาลองใหม่ในอีกสักครู่`,
  'exchange-not-accepted': $localize`ส่งของคืนได้หลังจากร้านรับเปลี่ยนแล้ว`,
  'price-changed': $localize`ราคาหรือส่วนลดเปลี่ยนไปแล้ว กรุณาตรวจสอบตะกร้าอีกครั้ง`,
  'cart-changed': $localize`สินค้าบางรายการไม่อยู่ในตะกร้าแล้ว กรุณาโหลดตะกร้าใหม่`,
  'items-unavailable': $localize`สินค้าบางรายการเลิกขายแล้ว กรุณาตรวจสอบตะกร้าอีกครั้ง`,
  'not-purchased': $localize`รีวิวได้เฉพาะสินค้าที่ซื้อและยืนยันรับแล้ว`,
  'wishlist-full': $localize`รายการโปรดเต็มแล้ว (200 รายการ) กรุณานำบางรายการออกก่อน`,
  'own-shop': $localize`นี่คือร้านของคุณเอง`,
  'shop-closed': $localize`ร้านนี้ปิดให้บริการแล้ว`,
  'shop-on-holiday': $localize`มีร้านที่หยุดพักอยู่ กรุณานำสินค้าของร้านนั้นออกก่อน`,
  'holiday-invalid': $localize`วันเปิดอีกครั้งต้องอยู่หลังวันนี้และหลังวันเริ่มหยุด และหยุดได้ไม่เกิน 90 วัน`,
  'chat-unread': $localize`ส่งไปหลายข้อความแล้ว กรุณารอให้อีกฝ่ายอ่านก่อน`,
  'chat-closed': $localize`ผู้ดูแลระบบปิดแชตนี้แล้ว`,
  'already-reported': $localize`รายงานแชตนี้ไปแล้ว กรุณารอผู้ดูแลระบบ`,
  'content-reported': $localize`คุณรายงานเรื่องนี้ไปแล้ว กรุณารอผู้ดูแลระบบ`,
  'questions-waiting': $localize`คุณมีคำถามที่ร้านยังไม่ตอบ 3 ข้อแล้ว กรุณารอคำตอบก่อน`,
  'too-many-reports': $localize`คุณมีรายงานที่รอตรวจ 20 เรื่องแล้ว กรุณารอผู้ดูแลระบบก่อน`,
  'cart-full': $localize`ตะกร้าเต็มแล้ว กรุณาลบสินค้าบางรายการก่อน`,
  'saved-full': $localize`รายการเก็บไว้ซื้อทีหลังเต็มแล้ว กรุณาลบบางรายการก่อน`,
  'coupon-unavailable': $localize`คูปองที่เลือกใช้ไม่ได้แล้ว กรุณาตรวจสอบตะกร้าอีกครั้ง`,
  'member-coupons-used-up': $localize`ใช้คูปองสมาชิกของเดือนนี้ครบแล้ว กรุณาตรวจสอบตะกร้าอีกครั้ง`,
  'checkout-paid': $localize`รายการนี้ชำระเงินแล้ว กรุณายกเลิกที่หน้าคำสั่งซื้อแทน`,
  'payment-decided': $localize`รายการชำระเงินนี้มีผลไปแล้ว`,
  'cash-unavailable': $localize`รายการนี้เก็บเงินปลายทางไม่ได้ กรุณาเลือกวิธีชำระเงินอื่น`,
  'payment-expired': $localize`หมดเวลาชำระเงินแล้ว`,
  'wallet-insufficient': $localize`เงินในกระเป๋าไม่พอ ยังไม่มีการหักเงิน`,
  'already-refunded': $localize`คำสั่งซื้อนี้คืนเงินไปแล้ว`,
  'order-status-changed': $localize`สถานะคำสั่งซื้อเปลี่ยนไปแล้ว กรุณาโหลดหน้าใหม่`,
  'username-does-not-match': $localize`ชื่อผู้ใช้ไม่ตรงกับบัญชีนี้`,
  'orders-still-open': $localize`ยังมีคำสั่งซื้อที่ไม่เสร็จหรือเงินที่ยังคืนไม่ครบ รอให้เสร็จก่อนแล้วลองใหม่`,
  'wallet-not-empty': $localize`ยังมีเงินในกระเป๋าเงิน ใช้ให้หมดก่อน หรือเลือกยอมสละเงินที่เหลือ`,
  'following-full': $localize`ติดตามได้ไม่เกิน 200 ร้าน เลิกติดตามบางร้านก่อน`,
  'staff-unknown': $localize`ไม่พบชื่อผู้ใช้นี้ ให้อีกฝ่ายเข้าสู่ระบบอย่างน้อยหนึ่งครั้งก่อน`,
  'staff-has-duties': $localize`บัญชีผู้ขายและผู้ดูแลระบบเป็นพนักงานของร้านอื่นไม่ได้`,
  'staff-already-invited': $localize`คนนี้เป็นพนักงานหรือได้รับคำเชิญอยู่แล้ว`,
  'staff-limit': $localize`ร้านหนึ่งมีพนักงานได้ไม่เกิน 20 คน`,
  'staff-elsewhere': $localize`คุณเป็นพนักงานของอีกร้านอยู่ ต้องออกจากร้านนั้นก่อน`,
  'account-has-duties': $localize`บัญชีผู้ขายและผู้ดูแลระบบลบเองไม่ได้ กรุณาติดต่อผู้ดูแลระบบ`,
  'admin-login-protected': $localize`ปิดการยืนยันสองขั้นของผู้ดูแลระบบคนอื่นจากหน้านี้ไม่ได้`,
  'return-items-invalid': $localize`จำนวนที่เลือกไม่ตรงกับคำสั่งซื้อ กรุณาตรวจสอบอีกครั้ง`,
  'points-changed': $localize`แต้มที่ใช้ได้เปลี่ยนไป กรุณาตรวจสอบตะกร้าอีกครั้ง`,
  'tax-invoice-too-early': $localize`ขอใบกำกับภาษีได้หลังจากยืนยันรับสินค้าแล้ว`,
  'tax-invoice-worth-nothing': $localize`คำสั่งซื้อนี้ไม่มียอดที่ชำระ จึงออกใบกำกับภาษีไม่ได้`,
  'return-worth-nothing': $localize`สินค้าที่เลือกไม่มียอดให้คืนเงิน เพราะส่วนลดครอบคลุมทั้งหมดแล้ว`,
  'already-restocked': $localize`ใส่สินค้าของคำสั่งซื้อนี้กลับเข้าสต็อกไปแล้ว`,
  'plan-unavailable': $localize`ซื้อแพ็กเกจนี้ในตอนนี้ไม่ได้`,
  'no-membership': $localize`ยังไม่ได้เป็นสมาชิก จึงต่ออายุไม่ได้`,
  'address-book-full': $localize`บันทึกที่อยู่ครบ 10 แห่งแล้ว กรุณาลบที่อยู่เก่าก่อน`,
  // Shops
  'already-applied': $localize`มีใบสมัครที่รอตรวจหรืออนุมัติแล้ว`,
  'product-changed': $localize`มีคนแก้ไขสินค้านี้ไปก่อนแล้ว กรุณาโหลดหน้าใหม่แล้วแก้อีกครั้ง`,
  'description-missing': $localize`กรุณากรอกรายละเอียดสินค้าก่อนเปิดขาย`,
  'publish-time-invalid': $localize`เวลาเริ่มขายต้องอยู่หลังตอนนี้และไม่เกิน 180 วัน`,
  'group-duplicate': $localize`ชื่อกลุ่มสินค้าต้องไม่ซ้ำกัน`,
  'mall-name-fixed': $localize`ร้านใน Apirat Mall เปลี่ยนชื่อไม่ได้`,
  'sku-taken': $localize`SKU นี้ใช้กับสินค้าอื่นในร้านแล้ว`,
  'sku-duplicate': $localize`SKU ของแต่ละตัวเลือกต้องไม่ซ้ำกัน`,
  'options-duplicate': $localize`ชื่อหรือค่าของตัวเลือกต้องไม่ซ้ำกัน`,
  'price-invalid': $localize`ราคาต้องมากกว่า 0 และมีทศนิยมไม่เกิน 2 ตำแหน่ง`,
  'sale-invalid': $localize`ราคาลดต้องต่ำกว่าราคาปกติ มีอย่างน้อย 1 แบบ และเวลาสิ้นสุดต้องอยู่หลังเวลาเริ่ม`,
  'preorder-date-invalid': $localize`วันเริ่มส่งสินค้าสั่งจองต้องอยู่หลังวันนี้และไม่เกิน 180 วัน เขียนแบบ 2027-01-31`,
  'product-invalid': $localize`ข้อมูลตัวเลือกสินค้าไม่ครบหรือไม่ถูกต้อง`,
  'specs-invalid': $localize`ข้อมูลจำเพาะมีได้ไม่เกิน 20 บรรทัด ชื่อต้องไม่ซ้ำกัน และต้องกรอกให้ครบ`,
  'size-chart-invalid': $localize`ตารางไซซ์ต้องมีชื่อไซซ์และชื่อช่องวัดครบ และต้องไม่ซ้ำกัน`,
  'category-missing': $localize`กรุณาเลือกหมวดหมู่`,
  'csv-not-utf8': $localize`อ่านภาษาไทยในไฟล์ไม่ได้ ใน Excel ให้บันทึกเป็นชนิด "CSV UTF-8"`,
  'csv-quote-open': $localize`ไฟล์มีเครื่องหมาย " ที่ไม่ได้ปิด`,
  'csv-empty': $localize`ไฟล์นี้ไม่มีสินค้า`,
  'report-too-large': $localize`มีรายการมากเกิน 10,000 แถว กรุณาเลือกช่วงวันที่สั้นลง`,
  'csv-too-large': $localize`ไฟล์ใหญ่เกินไป (ไม่เกิน 2 MB และ 5,000 แถว)`,
  'csv-columns': $localize`ไฟล์ต้องมีคอลัมน์ name, description, category, sku และ price`,
  'csv-category-unknown': $localize`ไม่มีหมวดหมู่ชื่อนี้`,
  'csv-id-invalid': $localize`ไม่พบสินค้าตาม product_id นี้ในร้าน ถ้าเป็นสินค้าใหม่ให้เว้นว่าง`,
  'csv-weight-invalid': $localize`weight_grams ต้องเป็นจำนวนเต็ม หน่วยเป็นกรัม`,
  'sale-sold-out': $localize`ราคา Flash Sale เหลือไม่พอตามจำนวนที่เลือก ลดจำนวนหรือดูราคาล่าสุดในตะกร้า`,
  'sale-customer-limit': $localize`เกินจำนวนที่แต่ละคนซื้อได้ในราคา Flash Sale กรุณาลดจำนวน`,
  'csv-sale-limit-invalid': $localize`sale_quantity และ sale_per_customer ต้องเป็นจำนวนเต็ม`,
  'return-not-accepted': $localize`ส่งคืนได้หลังจากคำขอคืนสินค้าผ่านแล้ว`,
  'carrier-duplicate': $localize`เลือกขนส่งเดียวกันซ้ำไม่ได้`,
  'carrier-unavailable': $localize`ร้านเลิกใช้ขนส่งที่เลือกไว้แล้ว กรุณาตรวจตะกร้าอีกครั้ง`,
  'carrier-differs': $localize`ต้องส่งด้วยขนส่งที่ลูกค้าเลือกและจ่ายค่าส่งไว้`,
  'csv-stock-invalid': $localize`opening_stock ต้องเป็นจำนวนเต็ม 0–1,000,000`,
  'csv-time-invalid': $localize`เวลาของการลดราคาต้องเขียนแบบ 2027-01-31 18:00`,
  'picture-too-large': $localize`รูปต้องมีขนาดไม่เกิน 1 MB`,
  'coupons-full': $localize`เก็บคูปองครบจำนวนแล้ว กรุณาเอาบางใบออกก่อน`,
  'video-too-large': $localize`วิดีโอต้องมีขนาดไม่เกิน 15 MB`,
  'video-type': $localize`วิดีโอต้องเป็นไฟล์ MP4 หรือ WebM`,
  'pictures-full': $localize`รูปครบจำนวนแล้ว กรุณาลบบางรูปก่อน`,
  'picture-type': $localize`รูปต้องเป็นไฟล์ JPEG, PNG หรือ WebP`,
  'stock-changed': $localize`สต็อกเปลี่ยนไปแล้วระหว่างที่แก้ไข กรุณาโหลดหน้าใหม่`,
  'stock-reserved': $localize`จำนวนต้องไม่น้อยกว่าที่ถูกจองไว้ในคำสั่งซื้อ`,
  'coupon-code-taken': $localize`รหัสคูปองนี้มีคนใช้แล้ว`,
  'too-many-bundles': $localize`ร้านมีโปรโมชันที่ยังไม่หมดอายุครบ 20 รายการแล้ว`,
  // Administration
  'second-factor-required': $localize`ผู้ดูแลระบบต้องเปิดการยืนยันสองขั้นด้วยแอปก่อน`,
  'login-too-old': $localize`กรุณายืนยันตัวตนอีกครั้งก่อนทำรายการนี้`,
  'already-reviewed': $localize`ใบสมัครนี้ถูกตรวจไปแล้ว กรุณาโหลดหน้าใหม่`,
  'seller-is-blocked': $localize`เจ้าของร้านนี้ถูกระงับอยู่`,
  'applicant-blocked': $localize`บัญชีของผู้สมัครถูกระงับอยู่`,
  'admin-not-blockable': $localize`ระงับบัญชีผู้ดูแลระบบไม่ได้`,
  'category-slug-taken': $localize`มีหมวดหมู่ที่ใช้ชื่อในลิงก์นี้แล้ว`,
  'category-levels': $localize`หมวดหมู่มีได้สองชั้น หมวดที่มีหมวดย่อยอยู่แล้วย้ายไปอยู่ใต้หมวดอื่นไม่ได้`,
  'category-not-empty': $localize`ยังมีหมวดย่อยอยู่ใต้หมวดนี้ กรุณาย้ายหรือลบหมวดย่อยก่อน`,
  'categories-changed': $localize`รายการหมวดหมู่เปลี่ยนไปแล้ว กรุณาลองใหม่`,
  'synonyms-too-few': $localize`ใส่คำที่ต่างกันอย่างน้อย 2 คำ`,
  'synonym-taken': $localize`มีคำที่อยู่ในกลุ่มอื่นแล้ว กรุณาแก้กลุ่มนั้นแทน`,
  'dead-letter-decided': $localize`ไม่พบเหตุการณ์นี้ หรือมีคนจัดการไปแล้ว`,
  'dead-letter-expired': $localize`เหตุการณ์นี้เก่าเกินกว่าจะส่งซ้ำได้อย่างปลอดภัย ทำได้เพียงทิ้ง`,
};

const BY_STATUS: Readonly<Record<number, string>> = {
  0: $localize`เชื่อมต่อระบบไม่ได้ กรุณาลองใหม่อีกครั้ง`,
  400: $localize`ข้อมูลที่ส่งไม่ถูกต้อง กรุณาตรวจสอบอีกครั้ง`,
  401: $localize`เซสชันหมดอายุ กรุณาเข้าสู่ระบบใหม่`,
  403: $localize`ไม่มีสิทธิ์ทำรายการนี้`,
  404: $localize`ไม่พบข้อมูลนี้ อาจถูกลบหรือปิดขายไปแล้ว`,
  409: $localize`ข้อมูลเปลี่ยนไปแล้ว กรุณาโหลดหน้าใหม่แล้วลองอีกครั้ง`,
  413: $localize`ไฟล์ใหญ่เกินไป`,
  429: $localize`ส่งคำขอถี่เกินไป กรุณารอสักครู่`,
  502: $localize`เชื่อมต่อระบบไม่ได้ กรุณาลองใหม่อีกครั้ง`,
  503: $localize`ระบบไม่พร้อมใช้งานชั่วคราว กรุณาลองใหม่`,
  504: $localize`เชื่อมต่อระบบไม่ได้ กรุณาลองใหม่อีกครั้ง`,
};

const FIELDS: Readonly<Record<string, string>> = {
  shopName: $localize`ชื่อร้าน`,
  name: $localize`ชื่อ`,
  texts: $localize`ข้อความ`,
  message: $localize`ข้อความ`,
  publishAt: $localize`เวลาเริ่มขาย`,
  groups: $localize`กลุ่มสินค้า`,
  description: $localize`รายละเอียด`,
  phone: $localize`เบอร์โทร`,
  pickupAddress: $localize`ที่อยู่รับสินค้า`,
  recipientName: $localize`ชื่อผู้รับ`,
  address: $localize`ที่อยู่`,
  categoryId: $localize`หมวดหมู่`,
  sku: 'SKU',
  slug: $localize`ชื่อในลิงก์`,
  moveProductsTo: $localize`หมวดหมู่ที่จะย้ายสินค้าไป`,
  price: $localize`ราคา`,
  specs: $localize`ข้อมูลจำเพาะ`,
  sizeChart: $localize`ตารางไซซ์`,
  optionGroups: $localize`ตัวเลือก`,
  optionValues: $localize`ตัวเลือก`,
  values: $localize`ค่าของตัวเลือก`,
  variants: $localize`รายการตัวเลือก`,
  shippingOptions: $localize`วิธีจัดส่ง`,
  baseFee: $localize`ค่าส่งเริ่มต้น`,
  upcountryExtra: $localize`ค่าส่งเพิ่มต่างจังหวัด`,
  remoteExtra: $localize`ค่าส่งเพิ่มพื้นที่ห่างไกล`,
  extraKgFee: $localize`ค่าส่งต่อกิโลกรัม`,
  weightGrams: $localize`น้ำหนัก`,
  perCustomer: $localize`จำนวนต่อคน`,
  postalCode: $localize`รหัสไปรษณีย์`,
  freeShippingFrom: $localize`ยอดส่งฟรี`,
  salePrice: $localize`ราคาลด`,
  startsAt: $localize`เวลาเริ่ม`,
  endsAt: $localize`เวลาสิ้นสุด`,
  onHand: $localize`จำนวนสต็อก`,
  quantity: $localize`จำนวน`,
  text: $localize`ข้อความ`,
  code: $localize`รหัสคูปอง`,
  couponCodes: $localize`คูปอง`,
  discountValue: $localize`ส่วนลด`,
  maxDiscount: $localize`ส่วนลดสูงสุด`,
  percent: $localize`เปอร์เซ็นต์ส่วนลด`,
  minQuantity: $localize`จำนวนชิ้นขั้นต่ำ`,
  minSpend: $localize`ยอดขั้นต่ำ`,
  expiresAt: $localize`วันหมดอายุ`,
  usageLimit: $localize`จำนวนสิทธิ์`,
  statement: $localize`เหตุผลที่สมัคร`,
  reason: $localize`เหตุผล`,
  username: $localize`ชื่อผู้ใช้`,
  permissions: $localize`สิทธิ์`,
  amount: $localize`จำนวนเงิน`,
  carrier: $localize`บริษัทขนส่ง`,
  trackingNumber: $localize`เลขพัสดุ`,
  trackingNumberGiven: $localize`เลขพัสดุ`,
};

/** Turns a backend ProblemDetail response into one message for the user. */
export function problemMessage(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return $localize`เกิดข้อผิดพลาดที่ไม่คาดคิด กรุณาลองใหม่`;
  }
  const problem = error.error as ProblemDetail | null;
  const byCode = BY_CODE[problem?.type?.split('/').at(-1) ?? ''];
  if (byCode) {
    return byCode;
  }
  const fields = Object.keys(problem?.errors ?? {}).map(fieldName);
  if (fields.length > 0) {
    return $localize`กรุณาตรวจสอบ: ${[...new Set(fields)].join(', ')}`;
  }
  return BY_STATUS[error.status] ?? $localize`คำขอไม่สำเร็จ (${error.status})`;
}

/** For a code that did not come as a ProblemDetail, with the field it is about if there is one. */
export function codeMessage(code: string, field: string | null): string {
  return field
    ? $localize`กรุณาตรวจสอบ: ${fieldName(field)}`
    : (BY_CODE[code] ?? $localize`ข้อมูลไม่ถูกต้อง กรุณาตรวจสอบอีกครั้ง`);
}

/** `product.variants[0].price` is about the price. */
function fieldName(path: string): string {
  const name = path
    .replace(/\[\d*\]/g, '')
    .split('.')
    .at(-1)!;
  return FIELDS[name] ?? name;
}
