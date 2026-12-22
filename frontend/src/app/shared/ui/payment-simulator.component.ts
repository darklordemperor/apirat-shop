import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { PaymentOutcome } from '../../core/api/api.models';
import { ShopButtonComponent } from './shop-button.component';

/** The three answers mock-payment-service can be asked for. */
@Component({
  selector: 'app-payment-simulator',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (timedOut()) {
      <p class="mt-3 text-sm text-brand-pink" role="alert">
        ผู้ให้บริการไม่ตอบกลับ ยังไม่มีการเก็บเงิน ลองใหม่ได้
      </p>
    }
    <p class="mt-4 text-xs text-ink-muted">ระบบชำระเงินจำลอง ไม่มีการใช้เงินจริง เลือกผลลัพธ์ที่ต้องการทดสอบ</p>
    <div class="mt-2 flex flex-wrap gap-2">
      <app-shop-button [disabled]="disabled()" (pressed)="pay.emit('SUCCESS')">
        ชำระเงินสำเร็จ
      </app-shop-button>
      <app-shop-button variant="secondary" [disabled]="disabled()" (pressed)="pay.emit('FAILURE')">
        จำลองถูกปฏิเสธ
      </app-shop-button>
      <app-shop-button variant="secondary" [disabled]="disabled()" (pressed)="pay.emit('TIMEOUT')">
        จำลองไม่ตอบกลับ
      </app-shop-button>
    </div>
  `,
})
export class PaymentSimulatorComponent {
  readonly disabled = input(false);
  readonly timedOut = input(false);
  readonly pay = output<PaymentOutcome>();
}
