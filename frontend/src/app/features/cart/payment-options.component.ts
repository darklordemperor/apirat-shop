import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CashRefusal, PaymentChoice, Wallet } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';

/** Undefined for choosing it on the page of the checkout. */
export type PlannedPayment = Extract<PaymentChoice, 'WALLET' | 'SUCCESS'> | 'CASH' | undefined;

const REFUSALS: Readonly<Record<CashRefusal | 'GIFT', string>> = {
  TOO_EXPENSIVE: $localize`ยอดรวมสูงเกินไปสำหรับเก็บเงินปลายทาง`,
  PARCELS_NOT_ACCEPTED: $localize`ใช้ไม่ได้ชั่วคราว เพราะมีพัสดุเก็บเงินปลายทางที่ไม่ได้รับหลายครั้ง`,
  GIFT: $localize`ใช้กับของขวัญไม่ได้ เพราะผู้รับจะต้องเป็นคนจ่าย`,
};

/** How the order will be paid as soon as its goods are reserved. */
@Component({
  selector: 'app-payment-options',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <fieldset class="space-y-3">
      <legend i18n class="sr-only">เลือกวิธีชำระเงิน</legend>
      @if (!wallet.error()) {
        <div class="flex items-start gap-2" data-testid="pay-option-wallet">
          <input
            id="pay-wallet"
            type="radio"
            name="payment"
            class="mt-1 accent-brand-primary"
            [checked]="choice() === 'WALLET'"
            [disabled]="missing() !== 0"
            (change)="wanted.set('WALLET')"
          />
          <div>
            <label i18n for="pay-wallet" class="font-medium">กระเป๋าเงิน</label>
            <p class="text-xs text-ink-muted">
              <ng-container i18n
                >คงเหลือ {{ wallet.hasValue() ? price(wallet.value().balance) : '…' }}
              </ng-container>
              @if (missing()) {
                <a
                  i18n
                  routerLink="/wallet"
                  class="font-semibold text-brand-primary hover:underline"
                  >ขาดอีก {{ price(missing()!) }} เติมเงิน →</a
                >
              }
            </p>
          </div>
        </div>
      }
      <label class="flex items-start gap-2">
        <input
          type="radio"
          name="payment"
          class="mt-1 accent-brand-primary"
          [checked]="choice() === 'SUCCESS'"
          (change)="wanted.set('SUCCESS')"
        />
        <span>
          <span i18n class="font-medium">บัตรจำลอง</span>
          <span i18n class="block text-xs text-ink-muted">ไม่มีการใช้เงินจริง</span>
        </span>
      </label>
      <label class="flex items-start gap-2" data-testid="pay-option-cash">
        <input
          type="radio"
          name="payment"
          class="mt-1 accent-brand-primary"
          [checked]="choice() === 'CASH'"
          [disabled]="!cashAllowed()"
          (change)="wanted.set('CASH')"
        />
        <span>
          <span i18n class="font-medium">เก็บเงินปลายทาง</span>
          <span class="block text-xs text-ink-muted">
            @if (cashRefusal(); as refusal) {
              {{ refusals[refusal] }}
            } @else {
              <ng-container i18n>จ่ายเงินสดกับขนส่งเมื่อได้รับพัสดุ แยกจ่ายทีละร้าน</ng-container>
            }
          </span>
        </span>
      </label>
      <label class="flex items-start gap-2">
        <input
          type="radio"
          name="payment"
          class="mt-1 accent-brand-primary"
          [checked]="choice() === undefined"
          (change)="wanted.set(undefined)"
        />
        <span>
          <span i18n class="font-medium">เลือกตอนชำระเงิน</span>
          <span i18n class="block text-xs text-ink-muted"
            >จองสินค้าก่อน แล้วค่อยจ่าย หรือทดสอบการจ่ายที่ไม่สำเร็จ</span
          >
        </span>
      </label>
    </fieldset>
  `,
})
export class PaymentOptionsComponent {
  /** Undefined until it is known. */
  readonly amount = input.required<number | undefined>();

  /** Null when the customer can pay on delivery, undefined while nobody knows. */
  readonly cashRefusal = input<CashRefusal | 'GIFT' | null>();
  readonly cashAllowed = computed(() => this.cashRefusal() === null);
  readonly refusals = REFUSALS;

  /** An error only hides this way to pay. */
  readonly wallet = httpResource<Wallet>(() => '/api/v1/wallet');
  /** What the wallet is short of; undefined while nobody knows. */
  readonly missing = computed(() => {
    const amount = this.amount();
    return this.wallet.hasValue() && amount !== undefined
      ? Math.max(0, amount - this.wallet.value().balance)
      : undefined;
  });
  /** 'ANY' until the customer chooses. */
  readonly wanted = signal<PlannedPayment | 'ANY'>('ANY');
  readonly choice = computed<PlannedPayment>(() => {
    const wanted = this.wanted();
    const canUseWallet = this.missing() === 0;
    if (
      wanted === 'ANY' ||
      (wanted === 'WALLET' && !canUseWallet) ||
      (wanted === 'CASH' && !this.cashAllowed())
    ) {
      return canUseWallet ? 'WALLET' : 'SUCCESS';
    }
    return wanted;
  });
  readonly price = formatPrice;
}
