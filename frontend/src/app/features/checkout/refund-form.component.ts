import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { OrderItem, Payment, PaymentOutcome, Units } from '../../core/api/api.models';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { allUnits, UnitPickerComponent } from './unit-picker.component';

export interface RefundChoice {
  /** Empty unless the form asks for it, like the next one. */
  readonly reason: string;
  readonly units: readonly Units[];
  readonly outcome: PaymentOutcome;
  readonly toWallet: boolean;
}

/** Asks where the money goes before an order is cancelled or returned. */
@Component({
  selector: 'app-refund-form',
  imports: [ShopButtonComponent, UnitPickerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <form
      class="mt-3 flex flex-wrap items-end gap-2 border-t border-border-subtle pt-3"
      (submit)="$event.preventDefault(); submit()"
    >
      @if (returnable().length > 0) {
        @if (severalUnits()) {
          <app-unit-picker
            label="จำนวนที่ต้องการคืน"
            [items]="returnable()"
            [units]="units()"
            (unitsChange)="units.set($event)"
          />
          <p class="w-full text-xs text-ink-muted">
            คืนบางชิ้นได้เงินคืนตามที่จ่ายจริงหลังหักส่วนลด แต่ไม่รวมค่าจัดส่ง คืนทั้งหมดได้คืนเต็มจำนวน
          </p>
        }
        <label class="w-full text-xs font-medium">
          เหตุผลที่ขอคืน
          <textarea
            class="field-input mt-1"
            rows="3"
            required
            maxlength="500"
            (input)="reason.set($any($event.target).value)"
            placeholder="เช่น สินค้าชำรุด ได้ของไม่ตรงกับที่สั่ง"
          ></textarea>
        </label>
      }
      @if (paidFromWallet()) {
        <p class="w-full text-sm">เงินจะคืนเข้ากระเป๋าเงิน เพราะจ่ายด้วยกระเป๋าเงิน</p>
      } @else {
        <label class="text-xs font-medium">
          คืนเงินไปที่
          <select
            class="field-select mt-1"
            (change)="toWallet.set($any($event.target).value === 'WALLET')"
          >
            <option value="ORIGINAL">ช่องทางที่จ่ายมา</option>
            <option value="WALLET">กระเป๋าเงิน</option>
          </select>
        </label>
      }
      @if (!paidFromWallet() && !toWallet()) {
        <label class="text-xs font-medium">
          ผลการคืนเงินจำลอง
          <select class="field-select mt-1" (change)="outcome.set($any($event.target).value)">
            <option value="SUCCESS">คืนเงินสำเร็จ</option>
            <option value="FAILURE">ถูกปฏิเสธ</option>
            <option value="TIMEOUT">ไม่ตอบกลับ</option>
          </select>
        </label>
      }
      <app-shop-button type="submit" [disabled]="busy()">{{ confirmLabel() }}</app-shop-button>
      <app-shop-button variant="secondary" (pressed)="dismissed.emit()">
        {{ dismissLabel() }}
      </app-shop-button>
    </form>
  `,
})
export class RefundFormComponent {
  readonly checkoutId = input.required<string>();
  readonly confirmLabel = input.required<string>();
  readonly dismissLabel = input.required<string>();
  /** The items of an order to return; then the form also asks why. Nothing when it is cancelled as a whole. */
  readonly returnable = input<readonly OrderItem[]>([]);
  readonly busy = input(false);
  readonly confirmed = output<RefundChoice>();
  readonly dismissed = output<void>();

  private readonly payment = httpResource<Payment>(() => `/api/v1/payments/${this.checkoutId()}`);
  /** The payment service decides; an error here only leaves a choice on screen that has no effect. */
  readonly paidFromWallet = computed(
    () => this.payment.hasValue() && this.payment.value().fromWallet,
  );
  readonly units = linkedSignal(() => allUnits(this.returnable()));
  readonly severalUnits = computed(
    () => this.returnable().reduce((sum, item) => sum + item.quantity, 0) > 1,
  );
  readonly reason = signal('');
  readonly toWallet = signal(false);
  readonly outcome = signal<PaymentOutcome>('SUCCESS');

  protected submit(): void {
    const reason = this.reason().trim();
    if (this.returnable().length === 0 || (reason && this.units().length > 0)) {
      this.confirmed.emit({
        reason,
        units: this.units(),
        outcome: this.outcome(),
        toWallet: this.toWallet(),
      });
    }
  }
}
