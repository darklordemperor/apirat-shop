import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PaymentChoice, Wallet } from '../../core/api/api.models';
import { formatPrice } from '../format-price';
import { ShopButtonComponent } from './shop-button.component';

/** Pays from the wallet, or with one of the three answers mock-payment-service can be asked for. */
@Component({
  selector: 'app-payment-simulator',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (timedOut()) {
      <p i18n class="mt-3 text-sm text-danger" role="alert">
        ผู้ให้บริการไม่ตอบกลับ ยังไม่มีการเก็บเงิน ลองใหม่ได้
      </p>
    }
    @if (!wallet.error()) {
      <!-- Here from the start: appearing later, it would push the buttons away from under a finger -->
      @let balance = wallet.hasValue() ? wallet.value().balance : undefined;
      <div
        class="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-border-subtle p-3 text-sm"
        data-testid="pay-from-wallet"
      >
        <p i18n>
          กระเป๋าเงิน คงเหลือ <strong>{{ balance === undefined ? '…' : price(balance) }}</strong>
        </p>
        @if (balance === undefined || balance >= amount()) {
          <app-shop-button
            i18n
            [disabled]="disabled() || balance === undefined"
            (pressed)="pay.emit('WALLET')"
          >
            จ่ายด้วยกระเป๋าเงิน
          </app-shop-button>
        } @else {
          <a i18n routerLink="/wallet" class="font-semibold text-brand-primary hover:underline">
            ขาดอีก {{ price(amount() - balance) }} เติมเงิน →
          </a>
        }
      </div>
    }
    <p i18n class="mt-4 text-xs text-ink-muted">
      ระบบชำระเงินจำลอง ไม่มีการใช้เงินจริง เลือกผลลัพธ์ที่ต้องการทดสอบ
    </p>
    <div class="mt-2 flex flex-wrap gap-2">
      <app-shop-button i18n [disabled]="disabled()" (pressed)="pay.emit('SUCCESS')">
        ชำระเงินสำเร็จ
      </app-shop-button>
      <app-shop-button
        i18n
        variant="secondary"
        [disabled]="disabled()"
        (pressed)="pay.emit('FAILURE')"
      >
        จำลองถูกปฏิเสธ
      </app-shop-button>
      <app-shop-button
        i18n
        variant="secondary"
        [disabled]="disabled()"
        (pressed)="pay.emit('TIMEOUT')"
      >
        จำลองไม่ตอบกลับ
      </app-shop-button>
    </div>
  `,
})
export class PaymentSimulatorComponent {
  readonly amount = input.required<number>();
  readonly disabled = input(false);
  readonly timedOut = input(false);
  readonly pay = output<PaymentChoice>();

  /** An error only hides this way to pay. */
  readonly wallet = httpResource<Wallet>(() => '/api/v1/wallet');
  readonly price = formatPrice;
}
