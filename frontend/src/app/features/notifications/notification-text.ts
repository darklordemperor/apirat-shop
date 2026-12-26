import { AppNotification, NotificationKind } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';

interface Text {
  readonly title: string;
  readonly body: (shop: string, products: string, price: string) => string;
  /** Without one it leads to the product. */
  readonly link?: string;
}

const TEXTS: Record<NotificationKind, Text> = {
  ORDER_SHIPPED: {
    title: $localize`ร้านส่งสินค้าแล้ว`,
    body: (shop, products) => $localize`${products} จากร้าน ${shop} กำลังเดินทางมาหาคุณ`,
    link: '/orders',
  },
  ORDER_DELIVERED: {
    title: $localize`พัสดุถึงแล้ว`,
    body: (shop, products) =>
      $localize`${products} จากร้าน ${shop} ถึงปลายทางแล้ว ตรวจของก่อนกดได้รับสินค้า`,
    link: '/orders',
  },
  ORDER_NOT_SHIPPED: {
    title: $localize`คำสั่งซื้อถูกยกเลิก`,
    body: (shop, products) =>
      $localize`ร้าน ${shop} ไม่ได้ส่ง ${products} ภายในกำหนด ถ้าจ่ายเงินแล้ว ระบบกำลังคืนให้คุณ`,
    link: '/orders',
  },
  ORDER_SELLER_BLOCKED: {
    title: $localize`คำสั่งซื้อถูกยกเลิก`,
    body: (shop, products) =>
      $localize`ร้าน ${shop} ถูกระงับ ถ้าจ่ายค่า ${products} แล้ว ระบบกำลังคืนเงินให้คุณ`,
    link: '/orders',
  },
  ORDER_NOT_ACCEPTED: {
    title: $localize`ส่งพัสดุเก็บเงินปลายทางไม่สำเร็จ`,
    body: (shop, products) => $localize`${products} กลับไปที่ร้าน ${shop} แล้ว คำสั่งซื้อจึงถูกยกเลิก`,
    link: '/orders',
  },
  ORDER_AUTO_COMPLETED: {
    title: $localize`คำสั่งซื้อสำเร็จแล้ว`,
    body: (shop, products) => $localize`ครบกำหนดยืนยันรับ ${products} จากร้าน ${shop} ระบบจึงปิดคำสั่งซื้อให้`,
    link: '/orders',
  },
  ORDER_REFUNDED: {
    title: $localize`คืนเงินแล้ว`,
    body: (shop, products) => $localize`ค่า ${products} จากร้าน ${shop} คืนให้คุณแล้ว`,
    link: '/orders',
  },
  ORDER_RETURN_REFUSED: {
    title: $localize`ร้านไม่รับคืนสินค้า`,
    body: (shop, products) =>
      $localize`ร้าน ${shop} ไม่รับคืน ${products} ผู้ดูแลระบบจะอ่านเหตุผลของทั้งสองฝ่ายแล้วตัดสิน`,
    link: '/orders',
  },
  ORDER_RETURN_ACCEPTED: {
    title: $localize`คำขอคืนสินค้าผ่านแล้ว`,
    body: (shop, products) => $localize`ระบบกำลังคืนเงินค่า ${products} จากร้าน ${shop} ให้คุณ`,
    link: '/orders',
  },
  ORDER_RETURN_REJECTED: {
    title: $localize`คำขอคืนสินค้าไม่ผ่าน`,
    body: (shop, products) =>
      $localize`ผู้ดูแลระบบตัดสินไม่ให้คืน ${products} จากร้าน ${shop} ดูเหตุผลได้ในคำสั่งซื้อ`,
    link: '/orders',
  },
  ORDER_EXCHANGE_ACCEPTED: {
    title: $localize`ร้านรับเปลี่ยนสินค้าแล้ว`,
    body: (shop, products) => $localize`ส่ง ${products} คืนร้าน ${shop} แล้วใส่เลขพัสดุไว้ในคำสั่งซื้อ`,
    link: '/orders',
  },
  ORDER_EXCHANGE_SHIPPED: {
    title: $localize`ร้านส่งสินค้าชิ้นใหม่แล้ว`,
    body: (shop, products) => $localize`ร้าน ${shop} ส่ง ${products} ที่เปลี่ยนให้แล้ว`,
    link: '/orders',
  },
  ORDER_EXCHANGE_REFUSED: {
    title: $localize`ร้านไม่รับเปลี่ยนสินค้า`,
    body: (shop, products) =>
      $localize`ดูเหตุผลของร้าน ${shop} เรื่อง ${products} ได้ในคำสั่งซื้อ ยังขอคืนสินค้าได้`,
    link: '/orders',
  },
  ORDER_EXCHANGE_SOLD_OUT: {
    title: $localize`แบบที่ขอเปลี่ยนหมดแล้ว`,
    body: (shop, products) => $localize`${products} จากร้าน ${shop} เหลือไม่พอ เลือกแบบอื่นหรือขอคืนสินค้าได้`,
    link: '/orders',
  },
  ORDER_EXCHANGE_EXPIRED: {
    title: $localize`คำขอเปลี่ยนสินค้าหมดเวลา`,
    body: (shop, products) =>
      $localize`การเปลี่ยน ${products} กับร้าน ${shop} ไม่เสร็จในเวลาที่กำหนด ยังขอคืนสินค้าได้`,
    link: '/orders',
  },
  SALE_NEW: {
    title: $localize`มีคำสั่งซื้อใหม่`,
    body: (_, products) => $localize`ลูกค้าชำระเงินค่า ${products} แล้ว รอจัดส่ง`,
    link: '/seller/orders',
  },
  SALE_CANCELLED: {
    title: $localize`คำสั่งซื้อถูกยกเลิก`,
    body: (_, products) => $localize`ไม่ต้องส่ง ${products} แล้ว สินค้ากลับเข้าสต็อกของร้าน`,
    link: '/seller/orders',
  },
  SALE_NOT_SHIPPED: {
    title: $localize`คำสั่งซื้อถูกยกเลิกเพราะเลยกำหนดส่ง`,
    body: (_, products) => $localize`${products} กลับเข้าสต็อกของร้าน และระบบคืนเงินให้ลูกค้า`,
    link: '/seller/orders',
  },
  SALE_COMPLETED: {
    title: $localize`คำสั่งซื้อสำเร็จ`,
    body: (_, products) => $localize`รายได้จาก ${products} กำลังเข้ากระเป๋าเงินของร้าน`,
    link: '/seller/earnings',
  },
  SALE_RETURN_REQUESTED: {
    title: $localize`ลูกค้าขอคืนสินค้า`,
    body: (_, products) => $localize`ตอบคำขอคืน ${products} ภายใน 7 วัน ไม่เช่นนั้นระบบจะคืนเงินให้ลูกค้าเอง`,
    link: '/seller/orders',
  },
  SALE_RETURNED: {
    title: $localize`คำสั่งซื้อถูกคืนเงินให้ลูกค้า`,
    body: (_, products) => $localize`ร้านไม่ได้รายได้จาก ${products} ดูรายละเอียดได้ในคำสั่งซื้อ`,
    link: '/seller/orders',
  },
  SALE_RETURN_DELIVERED: {
    title: $localize`สินค้าที่คืนถึงร้านแล้ว`,
    body: (_, products) => $localize`ตรวจสภาพ ${products} แล้วใส่กลับเข้าสต็อกได้`,
    link: '/seller/orders',
  },
  SALE_EXCHANGE_REQUESTED: {
    title: $localize`ลูกค้าขอเปลี่ยนสินค้า`,
    body: (_, products) => $localize`ตอบคำขอเปลี่ยน ${products} ภายใน 7 วัน ไม่เช่นนั้นคำขอจะหมดอายุ`,
    link: '/seller/orders',
  },
  SALE_EXCHANGE_EXPIRED: {
    title: $localize`คำขอเปลี่ยนสินค้าหมดเวลา`,
    body: (_, products) => $localize`การเปลี่ยน ${products} ไม่เสร็จในเวลาที่กำหนด ลูกค้ายังขอคืนเงินได้`,
    link: '/seller/orders',
  },
  SHOP_APPROVED: {
    title: $localize`ร้านของคุณได้รับอนุมัติแล้ว`,
    body: (shop) => $localize`ออกจากระบบแล้วเข้าใหม่ เพื่อเริ่มขายของในร้าน ${shop}`,
    link: '/sell',
  },
  STAFF_INVITED: {
    title: $localize`มีร้านชวนคุณเป็นพนักงาน`,
    body: (shop) => $localize`ร้าน ${shop} อยากให้คุณช่วยดูแลร้าน ดูสิทธิ์ที่ได้แล้วเลือกรับหรือไม่รับ`,
    link: '/staff-invitations',
  },
  SHOP_REJECTED: {
    title: $localize`ใบสมัครเปิดร้านไม่ผ่าน`,
    body: (shop) => $localize`ดูเหตุผลของร้าน ${shop} แล้วสมัครใหม่ได้`,
    link: '/sell',
  },
  PRODUCT_REVIEWED: {
    title: $localize`มีรีวิวใหม่`,
    body: (_, products) => $localize`ลูกค้ารีวิว ${products} อ่านและตอบกลับได้เลย`,
    link: '/seller/reviews',
  },
  REVIEW_REPLIED: {
    title: $localize`ร้านตอบรีวิวของคุณแล้ว`,
    body: (shop, products) => $localize`อ่านคำตอบของร้าน ${shop} ได้ที่หน้า ${products}`,
  },
  REVIEW_REMINDER: {
    title: $localize`ของที่ได้รับเป็นอย่างไรบ้าง`,
    body: (shop, products) => $localize`รีวิว ${products} จากร้าน ${shop} ช่วยให้คนอื่นเลือกซื้อได้ง่ายขึ้น`,
  },
  PRODUCT_LOW_STOCK: {
    title: $localize`สต็อกใกล้หมด`,
    body: (_, products) => $localize`${products} เหลือไม่กี่ชิ้น เติมสต็อกหรือดูจำนวนที่เหลือได้ใน Seller Center`,
    link: '/seller',
  },
  COUPON_EXPIRES: {
    title: $localize`คูปองใกล้หมดอายุ`,
    body: (_, code) => $localize`คูปอง ${code} ที่เก็บไว้จะหมดอายุภายใน 1 วัน`,
    link: '/coupons',
  },
  PRODUCT_QUESTION: {
    title: $localize`มีคนถามเรื่องสินค้า`,
    body: (_, products) => $localize`ลูกค้าถามเรื่อง ${products} ทุกคนจะเห็นเมื่อร้านตอบ`,
    link: '/seller/questions',
  },
  QUESTION_ANSWERED: {
    title: $localize`ร้านตอบคำถามของคุณแล้ว`,
    body: (shop, products) => $localize`อ่านคำตอบของร้าน ${shop} ได้ที่หน้า ${products}`,
  },
  WISH_BACK_IN_STOCK: {
    title: $localize`ของในรายการโปรดกลับมาแล้ว`,
    body: (shop, products) => $localize`${products} จากร้าน ${shop} มีของอีกครั้ง`,
  },
  WISH_PRICE_DROPPED: {
    title: $localize`ของในรายการโปรดลดราคา`,
    body: (shop, products, price) => $localize`${products} จากร้าน ${shop} เหลือเริ่มต้น ${price}`,
  },
  FOLLOWED_NEW_PRODUCT: {
    title: $localize`ร้านที่ติดตามมีสินค้าใหม่`,
    body: (shop, products, price) => $localize`ร้าน ${shop} ลงขาย ${products} เริ่มต้น ${price}`,
  },
  FOLLOWED_SALE_STARTED: {
    title: $localize`Flash Sale จากร้านที่ติดตาม`,
    body: (shop, products, price) =>
      $localize`${products} จากร้าน ${shop} เหลือเริ่มต้น ${price} มีจำนวนจำกัด`,
  },
  ADMIN_RETURN_DISPUTED: {
    title: $localize`คำขอคืนสินค้ารอคุณตัดสิน`,
    body: (shop, products) => $localize`ร้าน ${shop} ไม่รับคืน ${products} อ่านเหตุผลของทั้งสองฝ่ายแล้วตัดสิน`,
    link: '/admin/returns',
  },
  CHAT_FROM_SHOP: {
    title: $localize`ร้านส่งข้อความถึงคุณ`,
    body: (shop) => $localize`อ่านและตอบร้าน ${shop} ได้ในแชต`,
    link: '/messages',
  },
  CHAT_FROM_CUSTOMER: {
    title: $localize`ลูกค้าส่งข้อความถึงร้าน`,
    body: () => $localize`อ่านและตอบได้ในแชตของร้าน`,
    link: '/seller/messages',
  },
  MEMBERSHIP_RENEWS_SOON: {
    title: $localize`ใกล้ถึงวันต่ออายุสมาชิก`,
    body: (_, tier, price) =>
      $localize`จะหัก ${price} จากกระเป๋าเงินเพื่อต่อสมาชิก ${tier} ดูวันที่หักหรือปิดการต่ออายุได้ที่หน้าสมาชิก`,
    link: '/membership',
  },
  MEMBERSHIP_RENEWED: {
    title: $localize`ต่ออายุสมาชิกแล้ว`,
    body: (_, tier, price) => $localize`หัก ${price} จากกระเป๋าเงิน สมาชิก ${tier} ใช้ต่อได้อีกหนึ่งรอบ`,
    link: '/membership',
  },
  MEMBERSHIP_NOT_PAID: {
    title: $localize`เงินในกระเป๋าไม่พอต่ออายุสมาชิก`,
    body: (_, tier, price) =>
      $localize`สมาชิก ${tier} ต้องใช้ ${price} เติมเงินแล้วระบบจะลองหักใหม่ในวันถัดไป`,
    link: '/wallet',
  },
  MEMBERSHIP_ENDED: {
    title: $localize`สมาชิกหมดอายุแล้ว`,
    body: (_, tier) => $localize`ต่ออายุสมาชิก ${tier} ไม่สำเร็จ จะไม่มีการหักเงินอีก สมัครใหม่ได้ทุกเมื่อ`,
    link: '/membership',
  },
};

export function notificationText(item: AppNotification): {
  readonly title: string;
  readonly body: string;
  readonly link: string;
} {
  const { title, body, link } = TEXTS[item.kind];
  const products =
    (item.productName ?? '') +
    (item.otherProducts > 0 ? $localize` และอีก ${item.otherProducts} รายการ` : '');
  return {
    title,
    body: body(item.shopName, products, formatPrice(item.price ?? 0)),
    link: link ?? `/products/${item.productSlug}`,
  };
}
