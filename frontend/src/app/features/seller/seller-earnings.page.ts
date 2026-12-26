import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { PendingEarnings } from '../../core/api/api.models';
import { ReportDownloadComponent } from './report-download.component';
import { problemMessage } from '../../core/api/problem';
import { formatPrice } from '../../shared/format-price';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { WalletPanelComponent } from '../wallet/wallet-panel.component';

@Component({
  selector: 'app-seller-earnings-page',
  imports: [ReportDownloadComponent, SkeletonComponent, WalletPanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="max-w-2xl space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">รายได้ของร้าน</h1>
      <div class="panel" data-testid="pending-earnings">
        <h2 i18n class="text-sm text-ink-muted">รอเข้า</h2>
        @if (pending.hasValue()) {
          <p class="text-2xl font-bold">{{ price(pending.value().sellerAmount) }}</p>
          <p i18n class="mt-1 text-xs text-ink-muted">
            จากคำสั่งซื้อที่ชำระแล้วแต่ลูกค้ายังไม่ยืนยันรับของ หักค่าธรรมเนียม
            {{ price(pending.value().commission) }} แล้ว ถ้าคำสั่งซื้อถูกยกเลิก ยอดนี้จะลดลง
          </p>
        } @else if (pending.error()) {
          <p class="text-sm text-danger" role="alert">{{ message(pending.error()) }}</p>
        } @else {
          <app-skeleton shape="lines" [count]="3" />
        }
      </div>
      <app-wallet-panel
        url="/api/v1/seller/wallet"
        transferPath="withdrawals"
        balanceLabel="ถอนได้"
        i18n-balanceLabel
        action="ถอนเงิน"
        i18n-action
      />
      <div class="panel space-y-3">
        <h2 i18n class="font-bold">ดาวน์โหลดรายการเดินบัญชี</h2>
        <app-report-download kind="earnings" />
      </div>
    </section>
  `,
})
export class SellerEarningsPageComponent {
  readonly pending = httpResource<PendingEarnings>(() => '/api/v1/seller/orders/pending-earnings');
  readonly price = formatPrice;
  readonly message = problemMessage;
}
