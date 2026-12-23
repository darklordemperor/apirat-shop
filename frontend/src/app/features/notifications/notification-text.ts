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
    title: 'ร้านส่งสินค้าแล้ว',
    body: (shop, products) => `${products} จากร้าน ${shop} กำลังเดินทางมาหาคุณ`,
    link: '/orders',
  },
  ORDER_NOT_SHIPPED: {
    title: 'คำสั่งซื้อถูกยกเลิก',
    body: (shop, products) => `ร้าน ${shop} ไม่ได้ส่ง ${products} ภายในกำหนด ระบบกำลังคืนเงินให้คุณ`,
    link: '/orders',
  },
  ORDER_SELLER_BLOCKED: {
    title: 'คำสั่งซื้อถูกยกเลิก',
    body: (shop, products) => `ร้าน ${shop} ถูกระงับ ระบบกำลังคืนเงินค่า ${products} ให้คุณ`,
    link: '/orders',
  },
  ORDER_AUTO_COMPLETED: {
    title: 'คำสั่งซื้อสำเร็จแล้ว',
    body: (shop, products) => `ครบกำหนดยืนยันรับ ${products} จากร้าน ${shop} ระบบจึงปิดคำสั่งซื้อให้`,
    link: '/orders',
  },
  ORDER_REFUNDED: {
    title: 'คืนเงินแล้ว',
    body: (shop, products) => `ค่า ${products} จากร้าน ${shop} คืนให้คุณแล้ว`,
    link: '/orders',
  },
  ORDER_RETURN_REFUSED: {
    title: 'ร้านไม่รับคืนสินค้า',
    body: (shop, products) => `ร้าน ${shop} ไม่รับคืน ${products} ผู้ดูแลระบบจะอ่านเหตุผลของทั้งสองฝ่ายแล้วตัดสิน`,
    link: '/orders',
  },
  ORDER_RETURN_ACCEPTED: {
    title: 'คำขอคืนสินค้าผ่านแล้ว',
    body: (shop, products) => `ระบบกำลังคืนเงินค่า ${products} จากร้าน ${shop} ให้คุณ`,
    link: '/orders',
  },
  ORDER_RETURN_REJECTED: {
    title: 'คำขอคืนสินค้าไม่ผ่าน',
    body: (shop, products) => `ผู้ดูแลระบบตัดสินไม่ให้คืน ${products} จากร้าน ${shop} ดูเหตุผลได้ในคำสั่งซื้อ`,
    link: '/orders',
  },
  SALE_NEW: {
    title: 'มีคำสั่งซื้อใหม่',
    body: (_, products) => `ลูกค้าชำระเงินค่า ${products} แล้ว รอจัดส่ง`,
    link: '/seller/orders',
  },
  SALE_CANCELLED: {
    title: 'คำสั่งซื้อถูกยกเลิก',
    body: (_, products) => `ไม่ต้องส่ง ${products} แล้ว สินค้ากลับเข้าสต็อกของร้าน`,
    link: '/seller/orders',
  },
  SALE_NOT_SHIPPED: {
    title: 'คำสั่งซื้อถูกยกเลิกเพราะเลยกำหนดส่ง',
    body: (_, products) => `${products} กลับเข้าสต็อกของร้าน และระบบคืนเงินให้ลูกค้า`,
    link: '/seller/orders',
  },
  SALE_COMPLETED: {
    title: 'คำสั่งซื้อสำเร็จ',
    body: (_, products) => `รายได้จาก ${products} กำลังเข้ากระเป๋าเงินของร้าน`,
    link: '/seller/earnings',
  },
  SALE_RETURN_REQUESTED: {
    title: 'ลูกค้าขอคืนสินค้า',
    body: (_, products) => `ตอบคำขอคืน ${products} ภายใน 7 วัน ไม่เช่นนั้นระบบจะคืนเงินให้ลูกค้าเอง`,
    link: '/seller/orders',
  },
  SALE_RETURNED: {
    title: 'คำสั่งซื้อถูกคืนเงินให้ลูกค้า',
    body: (_, products) => `ร้านไม่ได้รายได้จาก ${products} ดูรายละเอียดได้ในคำสั่งซื้อ`,
    link: '/seller/orders',
  },
  SHOP_APPROVED: {
    title: 'ร้านของคุณได้รับอนุมัติแล้ว',
    body: (shop) => `ออกจากระบบแล้วเข้าใหม่ เพื่อเริ่มขายของในร้าน ${shop}`,
    link: '/sell',
  },
  SHOP_REJECTED: {
    title: 'ใบสมัครเปิดร้านไม่ผ่าน',
    body: (shop) => `ดูเหตุผลของร้าน ${shop} แล้วสมัครใหม่ได้`,
    link: '/sell',
  },
  PRODUCT_REVIEWED: {
    title: 'มีรีวิวใหม่',
    body: (_, products) => `ลูกค้ารีวิว ${products} อ่านและตอบกลับได้เลย`,
    link: '/seller/reviews',
  },
  REVIEW_REPLIED: {
    title: 'ร้านตอบรีวิวของคุณแล้ว',
    body: (shop, products) => `อ่านคำตอบของร้าน ${shop} ได้ที่หน้า ${products}`,
  },
  WISH_BACK_IN_STOCK: {
    title: 'ของในรายการโปรดกลับมาแล้ว',
    body: (shop, products) => `${products} จากร้าน ${shop} มีของอีกครั้ง`,
  },
  WISH_PRICE_DROPPED: {
    title: 'ของในรายการโปรดลดราคา',
    body: (shop, products, price) => `${products} จากร้าน ${shop} เหลือเริ่มต้น ${price}`,
  },
  ADMIN_RETURN_DISPUTED: {
    title: 'คำขอคืนสินค้ารอคุณตัดสิน',
    body: (shop, products) => `ร้าน ${shop} ไม่รับคืน ${products} อ่านเหตุผลของทั้งสองฝ่ายแล้วตัดสิน`,
    link: '/admin/returns',
  },
  CHAT_FROM_SHOP: {
    title: 'ร้านส่งข้อความถึงคุณ',
    body: (shop) => `อ่านและตอบร้าน ${shop} ได้ในแชต`,
    link: '/messages',
  },
  CHAT_FROM_CUSTOMER: {
    title: 'ลูกค้าส่งข้อความถึงร้าน',
    body: () => 'อ่านและตอบได้ในแชตของร้าน',
    link: '/seller/messages',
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
    (item.otherProducts > 0 ? ` และอีก ${item.otherProducts} รายการ` : '');
  return {
    title,
    body: body(item.shopName, products, formatPrice(item.price ?? 0)),
    link: link ?? `/products/${item.productSlug}`,
  };
}
