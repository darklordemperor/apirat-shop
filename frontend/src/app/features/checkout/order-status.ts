import {
  CancelReason,
  Carrier,
  ExchangeStatus,
  Order,
  OrderItem,
  OrderStatus,
} from '../../core/api/api.models';

export const ORDER_STATUS_LABELS: Readonly<Record<OrderStatus, string>> = {
  PENDING_STOCK: $localize`กำลังจองสินค้า`,
  PENDING_PAYMENT: $localize`รอชำระเงิน`,
  PAID: $localize`ชำระเงินแล้ว`,
  SHIPPED: $localize`จัดส่งแล้ว`,
  EXCHANGE_REQUESTED: $localize`ขอเปลี่ยนสินค้า`,
  EXCHANGE_ACCEPTED: $localize`กำลังเปลี่ยนสินค้า`,
  RETURN_REQUESTED: $localize`ขอคืนสินค้า`,
  RETURN_DISPUTED: $localize`รอผู้ดูแลระบบตัดสิน`,
  RETURNED: $localize`คืนสินค้าแล้ว`,
  COMPLETED: $localize`สำเร็จ`,
  CANCELLED: $localize`ยกเลิกแล้ว`,
};

/** An order that is paid on delivery is confirmed before anybody paid. */
export function orderStatusLabel(order: Order): string {
  return order.status === 'PAID' && order.cash
    ? $localize`ยืนยันแล้ว`
    : ORDER_STATUS_LABELS[order.status];
}

/** What the carrier still has to collect, or null. */
export function cashToCollect(order: Order): number | null {
  return order.cash && !order.cash.collectedAt && order.status !== 'CANCELLED' ? order.total : null;
}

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
  EXCHANGE_REQUESTED: WAITING,
  EXCHANGE_ACCEPTED: ACTIVE,
  RETURN_REQUESTED: WAITING,
  RETURN_DISPUTED: WAITING,
  RETURNED: CLOSED,
  COMPLETED: DONE,
  CANCELLED: CLOSED,
};

/** Only an order that was paid at some point has a receipt. */
export function wasPaid(order: Order): boolean {
  if (order.cash) {
    return order.cash.collectedAt !== null;
  }
  return (
    [
      'PAID',
      'SHIPPED',
      'EXCHANGE_REQUESTED',
      'EXCHANGE_ACCEPTED',
      'RETURN_REQUESTED',
      'RETURN_DISPUTED',
      'COMPLETED',
    ].includes(order.status) || order.refundStatus !== null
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

/** What the customer kept: one of each, also when the order has several variants of it. */
export function keptProducts(order: Order): readonly OrderItem[] {
  const kept = order.items.filter((item) => item.quantity > returnedQuantity(order, item));
  return kept.filter(
    (item, index, all) =>
      all.findIndex((other) => other.productSlug === item.productSlug) === index,
  );
}

/** After one of these the customer can still ask for another exchange. */
export function canExchange(order: Order): boolean {
  return order.exchange === null || order.exchange.status === 'SOLD_OUT';
}

export const EXCHANGE_STATUS_LABELS: Readonly<Record<ExchangeStatus, string>> = {
  REQUESTED: $localize`รอร้านตอบ`,
  ACCEPTED: $localize`ร้านรับเปลี่ยน`,
  SHIPPED: $localize`ร้านส่งชิ้นใหม่แล้ว`,
  REFUSED: $localize`ร้านไม่รับเปลี่ยน`,
  SOLD_OUT: $localize`แบบที่ขอหมดแล้ว`,
  EXPIRED: $localize`หมดเวลา`,
  WITHDRAWN: $localize`ลูกค้าไม่เปลี่ยนแล้ว`,
};

export const CANCEL_REASON_LABELS: Readonly<Record<CancelReason, string>> = {
  OUT_OF_STOCK: $localize`สินค้าไม่พอ`,
  STOCK_TIMEOUT: $localize`จองสินค้าไม่สำเร็จ`,
  PAYMENT_FAILED: $localize`ชำระเงินไม่ผ่าน`,
  PAYMENT_EXPIRED: $localize`เลยเวลาชำระเงิน`,
  CUSTOMER_CANCELLED: $localize`ลูกค้ายกเลิก`,
  NOT_SHIPPED: $localize`ร้านไม่ได้จัดส่งภายในเวลาที่กำหนด`,
  NOT_ACCEPTED: $localize`พัสดุเก็บเงินปลายทางกลับไปที่ร้าน`,
  SELLER_BLOCKED: $localize`ร้านถูกผู้ดูแลระบบระงับก่อนจัดส่ง`,
};

export const CARRIER_LABELS: Readonly<Record<Carrier, string>> = {
  THAILAND_POST: $localize`ไปรษณีย์ไทย`,
  FLASH_EXPRESS: 'Flash Express',
  J_AND_T: 'J&T Express',
  KEX: 'KEX Express',
  SPX: 'SPX Express',
  OTHER: $localize`ขนส่งอื่น`,
  SHOP: $localize`ร้านไปส่งเอง`,
};

/** What a customer chooses; the shop decides about `OTHER`. */
export function deliveryName(carrier: Carrier): string {
  return carrier === 'OTHER' ? $localize`จัดส่งมาตรฐาน` : CARRIER_LABELS[carrier];
}

export const REFUND_STATUS_LABELS: Readonly<Record<NonNullable<Order['refundStatus']>, string>> = {
  PENDING: $localize`กำลังคืนเงิน…`,
  PROCESSING: $localize`ผู้ให้บริการยังไม่ตอบกลับ ยังไม่ได้คืนเงิน`,
  SUCCEEDED: $localize`คืนเงินแล้ว`,
  FAILED: $localize`คืนเงินไม่สำเร็จ`,
};

export const REFUND_STATUS_COLORS: Readonly<Record<NonNullable<Order['refundStatus']>, string>> = {
  PENDING: WAITING,
  PROCESSING: WAITING,
  SUCCEEDED: DONE,
  FAILED,
};
