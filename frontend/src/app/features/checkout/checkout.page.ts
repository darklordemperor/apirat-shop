import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { CancelReason, Checkout, PaymentChoice } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPrice } from '../../shared/format-price';
import { PaymentSimulatorComponent } from '../../shared/ui/payment-simulator.component';
import { OrderCardComponent } from './order-card.component';
import { LOCALE } from '../../core/language';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const FAST_POLL_MS = 1000;
const SLOW_POLL_MS = 10_000;

const CANCEL_REASONS = {
  OUT_OF_STOCK: $localize`สินค้าบางรายการมีไม่พอ จึงยังไม่มีการเก็บเงิน สินค้ายังอยู่ในตะกร้า`,
  STOCK_TIMEOUT: $localize`ระบบจองสินค้าไม่ตอบกลับ จึงยังไม่มีการเก็บเงิน สินค้ายังอยู่ในตะกร้า กรุณาลองสั่งซื้ออีกครั้ง`,
  PAYMENT_FAILED: $localize`การชำระเงินถูกปฏิเสธ ระบบคืนสินค้าไว้ในตะกร้าให้แล้ว`,
  PAYMENT_EXPIRED: $localize`เลยเวลาชำระเงิน ระบบคืนสินค้าไว้ในตะกร้าให้แล้ว`,
  CUSTOMER_CANCELLED: $localize`คุณยกเลิกคำสั่งซื้อนี้ สินค้ากลับไปอยู่ในตะกร้าแล้ว`,
  NOT_SHIPPED: '',
  NOT_ACCEPTED: '',
  SELLER_BLOCKED: $localize`ร้านค้าร้านหนึ่งถูกระงับ จึงยังไม่มีการเก็บเงิน สินค้ากลับไปอยู่ในตะกร้าแล้ว`,
} satisfies Record<CancelReason, string>;

@Component({
  selector: 'app-checkout-page',
  imports: [OrderCardComponent, PaymentSimulatorComponent, RouterLink, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      @if (checkout.hasValue()) {
        @let current = checkout.value();
        <div class="panel" role="status" [attr.data-status]="current.status">
          @switch (current.status) {
            @case ('PENDING_STOCK') {
              <h1 i18n class="text-lg font-bold">กำลังจองสินค้า…</h1>
              <p i18n class="text-sm text-ink-muted">ใช้เวลาไม่กี่วินาที กรุณาอย่าปิดหน้านี้</p>
            }
            @case ('PENDING_PAYMENT') {
              <h1 i18n class="text-lg font-bold">รอชำระเงิน {{ price(current.grandTotal) }}</h1>
              <p i18n class="text-sm text-ink-muted">
                สินค้าถูกจองไว้ให้แล้ว กรุณาชำระภายใน {{ deadline() }}
              </p>
              @if (awaitingResult() || payingAsPlanned()) {
                <p i18n class="mt-3 text-sm font-medium text-brand-primary">กำลังยืนยันการชำระเงิน…</p>
              } @else {
                <app-payment-simulator
                  [amount]="current.grandTotal"
                  [disabled]="paying()"
                  [timedOut]="timedOut()"
                  (pay)="pay($event)"
                />
              }
            }
            @case ('CANCELLED') {
              <h1 i18n class="text-lg font-bold text-danger">คำสั่งซื้อถูกยกเลิก</h1>
              <p class="text-sm text-ink-muted">{{ cancelMessage() }}</p>
              <a
                i18n
                routerLink="/cart"
                class="mt-2 inline-block text-sm font-semibold text-brand-primary hover:underline"
              >
                กลับไปที่ตะกร้า →
              </a>
            }
            @default {
              @if (current.cashOnDelivery) {
                <h1 i18n class="text-lg font-bold">สั่งซื้อเรียบร้อย ขอบคุณที่สั่งซื้อ</h1>
                <p i18n class="text-sm text-ink-muted">
                  เตรียมเงิน {{ price(current.grandTotal) }} ไว้จ่ายเมื่อได้รับพัสดุ ถ้ามีหลายร้าน จ่ายแยกทีละพัสดุ
                </p>
              } @else {
                <h1 i18n class="text-lg font-bold">ชำระเงินเรียบร้อย ขอบคุณที่สั่งซื้อ</h1>
              }
              <a
                i18n
                routerLink="/orders"
                class="mt-2 inline-block text-sm font-semibold text-brand-primary hover:underline"
              >
                ดูคำสั่งซื้อทั้งหมด →
              </a>
            }
          }
          @if (canCancel()) {
            <button
              i18n
              type="button"
              class="mt-4 text-sm font-medium text-danger hover:underline disabled:opacity-50"
              [disabled]="paying()"
              (click)="cancel()"
            >
              ยกเลิกคำสั่งซื้อ
            </button>
          }
          @if (error()) {
            <p class="mt-3 text-sm text-danger" role="alert">{{ error() }}</p>
          }
        </div>

        @for (order of current.orders; track order.id) {
          <app-order-card [order]="order" />
        }
        <div class="panel text-sm">
          <h2 i18n class="font-bold">จัดส่งถึง</h2>
          <p>{{ current.recipientName }} · {{ current.phone }}</p>
          <p class="whitespace-pre-line text-ink-muted">{{ current.address }}</p>
        </div>
      } @else if (checkout.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(checkout.error()) }}</p>
      } @else {
        <app-skeleton shape="orders" [count]="2" />
      }
    </section>
  `,
})
export class CheckoutPageComponent {
  private readonly api = inject(ShopApi);
  private readonly checkoutId = inject(ActivatedRoute).snapshot.paramMap.get('id')!;

  readonly checkout = httpResource<Checkout>(() => `/api/v1/checkout/${this.checkoutId}`);
  readonly paying = signal(false);
  /** The charge was decided; the order changes as soon as that event reaches order-service. */
  readonly awaitingResult = signal(false);
  readonly timedOut = signal(false);
  /** Chosen when the order was confirmed. Used once, and gone when the page is loaded again. */
  private payWith = inject(Router).currentNavigation()?.extras.state?.['payWith'] as
    PaymentChoice | undefined;
  readonly payingAsPlanned = signal(this.payWith !== undefined);
  readonly error = signal('');
  readonly price = formatPrice;
  readonly message = problemMessage;

  readonly deadline = computed(() => {
    const expiresAt = this.checkout.hasValue() ? this.checkout.value().paymentExpiresAt : null;
    return expiresAt
      ? new Date(expiresAt).toLocaleTimeString(LOCALE, { hour: '2-digit', minute: '2-digit' })
      : '';
  });
  readonly canCancel = computed(() => {
    const status = this.checkout.hasValue() ? this.checkout.value().status : null;
    return status === 'PENDING_STOCK' || (status === 'PENDING_PAYMENT' && !this.awaitingResult());
  });
  readonly cancelMessage = computed(() => {
    const reason = this.checkout.hasValue() ? this.checkout.value().cancelReason : null;
    return reason ? CANCEL_REASONS[reason] : '';
  });

  constructor() {
    // Poll while the saga is running. Each finished load schedules the next one.
    effect((onCleanup) => {
      if (!this.checkout.hasValue() || this.checkout.isLoading()) {
        return;
      }
      const { status } = this.checkout.value();
      if (status === 'PENDING_PAYMENT' && this.payWith) {
        const choice = this.payWith;
        this.payWith = undefined;
        void untracked(() => this.pay(choice)).finally(() => this.payingAsPlanned.set(false));
      }
      if (status !== 'PENDING_STOCK' && status !== 'PENDING_PAYMENT') {
        return;
      }
      const fast = status === 'PENDING_STOCK' || this.awaitingResult();
      const timer = setTimeout(() => this.checkout.reload(), fast ? FAST_POLL_MS : SLOW_POLL_MS);
      onCleanup(() => clearTimeout(timer));
    });
  }

  async cancel(): Promise<void> {
    if (!confirm($localize`ยกเลิกคำสั่งซื้อทั้งหมดในรายการนี้ใช่หรือไม่?`)) {
      return;
    }
    this.paying.set(true);
    this.error.set('');
    try {
      this.checkout.set(await this.api.cancelCheckout(this.checkoutId));
    } catch (error) {
      this.error.set(problemMessage(error));
      this.checkout.reload();
    } finally {
      this.paying.set(false);
    }
  }

  async pay(choice: PaymentChoice): Promise<void> {
    this.paying.set(true);
    this.error.set('');
    this.timedOut.set(false);
    try {
      const payment = await this.api.pay(this.checkoutId, choice, crypto.randomUUID());
      this.timedOut.set(payment.status === 'PROCESSING');
      this.awaitingResult.set(payment.status !== 'PROCESSING');
    } catch (error) {
      this.error.set(problemMessage(error));
      this.checkout.reload();
    } finally {
      this.paying.set(false);
    }
  }
}
