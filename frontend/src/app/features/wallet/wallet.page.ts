import { ChangeDetectionStrategy, Component } from '@angular/core';
import { WalletPanelComponent } from './wallet-panel.component';

@Component({
  selector: 'app-wallet-page',
  imports: [WalletPanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="max-w-2xl space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">กระเป๋าเงิน</h1>
      <app-wallet-panel
        url="/api/v1/wallet"
        transferPath="top-ups"
        balanceLabel="ยอดเงินที่ใช้ได้"
        i18n-balanceLabel
        action="เติมเงิน"
        i18n-action
        [max]="50000"
      />
    </section>
  `,
})
export class WalletPageComponent {}
