import { CancelReason, Order, OrderStatus } from '../../core/api/api.models';

export const ORDER_STATUS_LABELS: Readonly<Record<OrderStatus, string>> = {
  PENDING_STOCK: 'กำลังจองสินค้า',
  PENDING_PAYMENT: 'รอชำระเงิน',
  PAID: 'ชำระเงินแล้ว',
  SHIPPED: 'จัดส่งแล้ว',
  COMPLETED: 'สำเร็จ',
  CANCELLED: 'ยกเลิกแล้ว',
};

export const CANCEL_REASON_LABELS: Readonly<Record<CancelReason, string>> = {
  OUT_OF_STOCK: 'สินค้าไม่พอ',
  STOCK_TIMEOUT: 'จองสินค้าไม่สำเร็จ',
  PAYMENT_FAILED: 'ชำระเงินไม่ผ่าน',
  PAYMENT_EXPIRED: 'เลยเวลาชำระเงิน',
  CUSTOMER_CANCELLED: 'ลูกค้ายกเลิก',
  NOT_SHIPPED: 'ร้านไม่ได้จัดส่งภายในเวลาที่กำหนด',
};

export const REFUND_STATUS_LABELS: Readonly<Record<NonNullable<Order['refundStatus']>, string>> = {
  PENDING: 'กำลังคืนเงิน…',
  PROCESSING: 'ผู้ให้บริการยังไม่ตอบกลับ ยังไม่ได้คืนเงิน',
  SUCCEEDED: 'คืนเงินแล้ว',
  FAILED: 'คืนเงินไม่สำเร็จ',
};
