import { CancelReason, Carrier, Order, OrderItem, OrderStatus } from '../../core/api/api.models';

export const ORDER_STATUS_LABELS: Readonly<Record<OrderStatus, string>> = {
  PENDING_STOCK: 'กำลังจองสินค้า',
  PENDING_PAYMENT: 'รอชำระเงิน',
  PAID: 'ชำระเงินแล้ว',
  SHIPPED: 'จัดส่งแล้ว',
  RETURN_REQUESTED: 'ขอคืนสินค้า',
  RETURN_DISPUTED: 'รอผู้ดูแลระบบตัดสิน',
  RETURNED: 'คืนสินค้าแล้ว',
  COMPLETED: 'สำเร็จ',
  CANCELLED: 'ยกเลิกแล้ว',
};

const WAITING = 'bg-amber-100 text-amber-900';
const ACTIVE = 'bg-sky-100 text-sky-900';
const DONE = 'bg-emerald-100 text-emerald-900';
const CLOSED = 'bg-slate-100 text-slate-700';
const FAILED = 'bg-red-100 text-red-800';

export const ORDER_STATUS_COLORS: Readonly<Record<OrderStatus, string>> = {
  PENDING_STOCK: WAITING,
  PENDING_PAYMENT: WAITING,
  PAID: ACTIVE,
  SHIPPED: ACTIVE,
  RETURN_REQUESTED: WAITING,
  RETURN_DISPUTED: WAITING,
  RETURNED: CLOSED,
  COMPLETED: DONE,
  CANCELLED: CLOSED,
};

/** Only an order that was paid at some point has a receipt. */
export function wasPaid(order: Order): boolean {
  return (
    ['PAID', 'SHIPPED', 'RETURN_REQUESTED', 'RETURN_DISPUTED', 'COMPLETED'].includes(
      order.status,
    ) || order.refundStatus !== null
  );
}

/** Whether the return of the order, or of a part of it, was accepted. */
export function returnAccepted(order: Order): boolean {
  return order.returnRequest !== null && order.refundStatus !== null;
}

/** Units of an item that went back to the shop. */
export function returnedQuantity(order: Order, item: OrderItem): number {
  return returnAccepted(order)
    ? (order.returnRequest!.items.find((returned) => returned.variantId === item.variantId)
        ?.quantity ?? 0)
    : 0;
}

export const CANCEL_REASON_LABELS: Readonly<Record<CancelReason, string>> = {
  OUT_OF_STOCK: 'สินค้าไม่พอ',
  STOCK_TIMEOUT: 'จองสินค้าไม่สำเร็จ',
  PAYMENT_FAILED: 'ชำระเงินไม่ผ่าน',
  PAYMENT_EXPIRED: 'เลยเวลาชำระเงิน',
  CUSTOMER_CANCELLED: 'ลูกค้ายกเลิก',
  NOT_SHIPPED: 'ร้านไม่ได้จัดส่งภายในเวลาที่กำหนด',
  SELLER_BLOCKED: 'ร้านถูกผู้ดูแลระบบระงับก่อนจัดส่ง',
};

export const CARRIER_LABELS: Readonly<Record<Carrier, string>> = {
  THAILAND_POST: 'ไปรษณีย์ไทย',
  FLASH_EXPRESS: 'Flash Express',
  J_AND_T: 'J&T Express',
  KEX: 'KEX Express',
  SPX: 'SPX Express',
  OTHER: 'ขนส่งอื่น',
  SHOP: 'ร้านไปส่งเอง',
};

export const REFUND_STATUS_LABELS: Readonly<Record<NonNullable<Order['refundStatus']>, string>> = {
  PENDING: 'กำลังคืนเงิน…',
  PROCESSING: 'ผู้ให้บริการยังไม่ตอบกลับ ยังไม่ได้คืนเงิน',
  SUCCEEDED: 'คืนเงินแล้ว',
  FAILED: 'คืนเงินไม่สำเร็จ',
};

export const REFUND_STATUS_COLORS: Readonly<Record<NonNullable<Order['refundStatus']>, string>> = {
  PENDING: WAITING,
  PROCESSING: WAITING,
  SUCCEEDED: DONE,
  FAILED,
};
