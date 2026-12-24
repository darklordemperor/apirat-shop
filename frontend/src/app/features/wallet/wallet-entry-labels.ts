import { WalletEntry } from '../../core/api/api.models';

export const WALLET_ENTRY_LABELS: Readonly<Record<WalletEntry['kind'], string>> = {
  TOP_UP: $localize`เติมเงิน`,
  FORFEITED: $localize`สละเงินเมื่อลบบัญชี`,
  PAYMENT: $localize`ชำระเงิน`,
  REFUND: $localize`เงินคืน`,
  SALE: $localize`รายได้จากคำสั่งซื้อ`,
  WITHDRAWAL: $localize`ถอนเงิน`,
};
