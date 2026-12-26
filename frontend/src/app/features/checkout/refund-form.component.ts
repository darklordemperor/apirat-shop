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
            i18n-label
            [items]="returnable()"
            [units]="units()"
            (unitsChange)="units.set($event)"
          />
          <p i18n class="w-full text-xs text-ink-muted">
            คืนบางชิ้นได้เงินคืนตามที่จ่ายจริงหลังหักส่วนลด แต่ไม่รวมค่าจัดส่ง คืนทั้งหมดได้คืนเต็มจำนวน
          </p>
        }
        <label class="w-full text-xs font-medium">
          <ng-container i18n>เหตุผลที่ขอคืน </ng-container>
          <textarea
            class="field-input mt-1"
            rows="3"
            required
            maxlength="500"
            (input)="reason.set($any($event.target).value)"
            placeholder="เช่น สินค้าชำรุด ได้ของไม่ตรงกับที่สั่ง"
            i18n-placeholder
          ></textarea>
        </label>
      }
      @if (paidInCash()) {
        <p i18n class="w-full text-sm">เงินจะคืนเข้ากระเป๋าเงิน เพราะจ่ายปลายทาง</p>
      } @else if (paidFromWallet()) {
        <p i18n class="w-full text-sm">เงินจะคืนเข้ากระเป๋าเงิน เพราะจ่ายด้วยกระเป๋าเงิน</p>
      } @else {
        <label class="text-xs font-medium">
          <ng-container i18n>คืนเงินไปที่ </ng-container>
          <select
            class="field-select mt-1"
            (change)="toWallet.set($any($event.target).value === 'WALLET')"
          >
            <option i18n value="ORIGINAL">ช่องทางที่จ่ายมา</option>
            <option i18n value="WALLET">กระเป๋าเงิน</option>
          </select>
        </label>
      }
      @if (!paidInCash() && !paidFromWallet() && !toWallet()) {
        <label class="text-xs font-medium">
          <ng-container i18n>ผลการคืนเงินจำลอง </ng-container>
          <select class="field-select mt-1" (change)="outcome.set($any($event.target).value)">
            <option i18n value="SUCCESS">คืนเงินสำเร็จ</option>
            <option i18n value="FAILURE">ถูกปฏิเสธ</option>
            <option i18n value="TIMEOUT">ไม่ตอบกลับ</option>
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
  readonly paidInCash = input(false);
  readonly busy = input(false);
  readonly confirmed = output<RefundChoice>();
  readonly dismissed = output<void>();

  private readonly payment = httpResource<Payment>(() => `/api/v1/payments/${this.checkoutId()}`);
  /** The payment service decides; an error here only leaves a choice on screen that has no effect. */
  readonly paidFromWallet = computed(
    () => this.payment.hasValue() && this.payment.value().fromWallet,
  );
  /** What the customer chose stays when the list of orders is loaded again, which any notification does. */
  readonly units = linkedSignal<readonly OrderItem[], readonly Units[]>({
    source: this.returnable,
    computation: (items, previous) =>
      previous && sameUnits(allUnits(previous.source), allUnits(items))
        ? previous.value
        : allUnits(items),
  });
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
        toWallet: this.paidInCash() || this.toWallet(),
      });
    }
  }
}

function sameUnits(a: readonly Units[], b: readonly Units[]): boolean {
  return (
    a.length === b.length &&
    a.every((unit, i) => unit.variantId === b[i].variantId && unit.quantity === b[i].quantity)
  );
}
