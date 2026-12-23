import { HttpErrorResponse, httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Order, OrderStatus, Page, Payment, PaymentOutcome } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { OrderCardComponent } from './order-card.component';
import { orderNumber } from './order-number';
import { wasPaid } from './order-status';

const REFUND_POLL_MS = 1500;

/** An order that was put into the cart again, but not completely. */
interface Reordered {
  readonly orderId: string;
  readonly added: readonly string[];
  /** Names of what is not sold any more. */
  readonly gone: readonly string[];
}

interface OrderTab {
  readonly label: string;
  /** Empty for every state. */
  readonly statuses: readonly OrderStatus[];
}

const TABS: readonly OrderTab[] = [
  { label: 'ทั้งหมด', statuses: [] },
  { label: 'รอชำระเงิน', statuses: ['PENDING_STOCK', 'PENDING_PAYMENT'] },
  { label: 'รอจัดส่ง', statuses: ['PAID'] },
  { label: 'กำลังจัดส่ง', statuses: ['SHIPPED'] },
  { label: 'สำเร็จ', statuses: ['COMPLETED'] },
  { label: 'ยกเลิก', statuses: ['CANCELLED'] },
];

@Component({
  selector: 'app-orders-page',
  imports: [OrderCardComponent, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      <h1 class="text-xl font-bold text-ink-primary">คำสั่งซื้อของฉัน</h1>
      <form
        class="flex gap-2"
        role="search"
        (submit)="$event.preventDefault(); search(numberInput.value)"
      >
        <input
          #numberInput
          type="search"
          class="field-input min-w-0 flex-1"
          maxlength="40"
          aria-label="เลขที่คำสั่งซื้อ"
          placeholder="เลขที่คำสั่งซื้อ เช่น A1B2C3D4"
        />
        <app-shop-button type="submit" variant="secondary">ค้นหา</app-shop-button>
      </form>
      <nav
        aria-label="สถานะคำสั่งซื้อ"
        class="-mx-4 flex gap-2 scroll-row px-4 text-sm sm:mx-0 sm:flex-wrap sm:px-0"
      >
        @for (tab of tabs; track tab.label) {
          <button
            type="button"
            class="shrink-0 rounded-full border px-3 py-1.5 font-medium"
            [class]="tab === selected() ? activeTab : idleTab"
            [attr.aria-pressed]="tab === selected()"
            (click)="show(tab)"
          >
            {{ tab.label }}
          </button>
        }
      </nav>
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }
      @if (orders.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(orders.error()) }}</p>
      } @else if (orders.hasValue()) {
        @for (order of orders.value().items; track order.id) {
          <app-order-card [order]="order">
            @switch (order.status) {
              @case ('PENDING_STOCK') {
                <a [routerLink]="['/checkout', order.checkoutId]" [class]="linkClass">
                  ดูการสั่งซื้อ →
                </a>
              }
              @case ('PENDING_PAYMENT') {
                <a [routerLink]="['/checkout', order.checkoutId]" [class]="linkClass">
                  ไปชำระเงิน →
                </a>
              }
              @case ('PAID') {
                @if (cancellingId() === order.id) {
                  <form
                    class="mt-3 flex flex-wrap items-end gap-2 border-t border-border-subtle pt-3"
                    (submit)="$event.preventDefault(); cancel(order)"
                  >
                    @if (paidFromWallet()) {
                      <p class="w-full text-sm">เงินจะคืนเข้ากระเป๋าเงิน เพราะจ่ายด้วยกระเป๋าเงิน</p>
                    } @else {
                      <label class="text-xs font-medium">
                        คืนเงินไปที่
                        <select
                          class="field-select mt-1"
                          (change)="refundToWallet.set($any($event.target).value === 'WALLET')"
                        >
                          <option value="ORIGINAL">ช่องทางที่จ่ายมา</option>
                          <option value="WALLET">กระเป๋าเงิน</option>
                        </select>
                      </label>
                    }
                    @if (!paidFromWallet() && !refundToWallet()) {
                      <label class="text-xs font-medium">
                        ผลการคืนเงินจำลอง
                        <select
                          class="field-select mt-1"
                          (change)="refundOutcome.set($any($event.target).value)"
                        >
                          <option value="SUCCESS">คืนเงินสำเร็จ</option>
                          <option value="FAILURE">ถูกปฏิเสธ</option>
                          <option value="TIMEOUT">ไม่ตอบกลับ</option>
                        </select>
                      </label>
                    }
                    <app-shop-button type="submit" [disabled]="busy()"> ยืนยันยกเลิก </app-shop-button>
                    <app-shop-button variant="secondary" (pressed)="cancellingId.set('')">
                      ไม่ยกเลิก
                    </app-shop-button>
                  </form>
                } @else {
                  <button
                    type="button"
                    class="mt-2 font-medium text-danger hover:underline"
                    (click)="startCancelling(order)"
                  >
                    ยกเลิกและขอคืนเงิน
                  </button>
                }
              }
              @case ('SHIPPED') {
                <div class="mt-3">
                  <app-shop-button [disabled]="busy()" (pressed)="confirmReceived(order)">
                    ได้รับสินค้าแล้ว
                  </app-shop-button>
                </div>
              }
              @case ('CANCELLED') {
                @if (order.refundStatus === 'FAILED' || order.refundStatus === 'PROCESSING') {
                  <div class="mt-3">
                    <app-shop-button
                      variant="secondary"
                      [disabled]="busy()"
                      (pressed)="retryRefund(order)"
                    >
                      ขอคืนเงินอีกครั้ง
                    </app-shop-button>
                    <p class="mt-2 text-xs text-ink-muted">
                      ระบบจะลองคืนเงินให้เองเป็นระยะ หรือกดลองตอนนี้ได้
                    </p>
                  </div>
                }
              }
            }
            @if (order.status !== 'PENDING_STOCK' && order.status !== 'PENDING_PAYMENT') {
              <div class="mt-3 flex flex-wrap items-center gap-4">
                <app-shop-button
                  variant="secondary"
                  [disabled]="busy()"
                  (pressed)="buyAgain(order)"
                >
                  ซื้ออีกครั้ง
                </app-shop-button>
                @if (paid(order)) {
                  <a
                    [routerLink]="['/orders', order.id, 'receipt']"
                    class="font-medium text-brand-primary hover:underline"
                    >ใบเสร็จ</a
                  >
                }
              </div>
            }
            @if (reordered(); as result) {
              @if (result.orderId === order.id) {
                <div class="mt-3 text-sm" role="status">
                  <p>ไม่ได้ขายแล้ว: {{ result.gone.join(', ') }}</p>
                  @if (result.added.length > 0) {
                    <a
                      routerLink="/cart"
                      [queryParams]="{ only: result.added.join() }"
                      class="font-medium text-brand-primary hover:underline"
                      >เพิ่มรายการที่เหลือลงตะกร้าแล้ว ไปที่ตะกร้า →</a
                    >
                  }
                </div>
              }
            }
          </app-order-card>
        } @empty {
          <p class="panel text-center text-sm text-ink-muted">
            {{ filtered() ? 'ไม่พบคำสั่งซื้อที่ค้นหา' : 'ยังไม่มีคำสั่งซื้อ' }}
          </p>
        }
        @if (orders.value().totalPages > 1 || page() > 0) {
          <div class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ orders.value().totalPages }}</span>
            <app-shop-button
              variant="secondary"
              [disabled]="page() + 1 >= orders.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
      } @else {
        <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
      }
    </section>
  `,
})
export class OrdersPageComponent {
  private readonly api = inject(ShopApi);
  private readonly router = inject(Router);

  readonly tabs = TABS;
  readonly selected = signal<OrderTab>(TABS[0]);
  readonly number = signal('');
  readonly filtered = computed(() => this.number() !== '' || this.selected() !== TABS[0]);
  readonly page = signal(0);
  readonly orders = httpResource<Page<Order>>(() => ({
    url: '/api/v1/orders',
    params: { page: this.page(), number: this.number(), status: this.selected().statuses },
  }));
  readonly activeTab = 'border-brand-primary text-brand-primary';
  readonly idleTab = 'border-border-subtle bg-surface-card text-ink-muted hover:text-ink-primary';
  readonly cancellingId = signal('');
  private readonly cancellingCheckout = signal<string | undefined>(undefined);
  private readonly payment = httpResource<Payment>(() => {
    const checkoutId = this.cancellingCheckout();
    return checkoutId && `/api/v1/payments/${checkoutId}`;
  });
  /** The payment service decides; an error here only leaves a choice on screen that has no effect. */
  readonly paidFromWallet = computed(
    () => this.payment.hasValue() && this.payment.value().fromWallet,
  );
  readonly refundToWallet = signal(false);
  readonly refundOutcome = signal<PaymentOutcome>('SUCCESS');
  readonly paid = wasPaid;
  readonly reordered = signal<Reordered | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly linkClass = 'mt-2 inline-block text-sm font-semibold text-brand-primary hover:underline';
  /** Refunds asked for again here: order-service hears about the result a moment later. */
  private readonly retried = signal<ReadonlySet<string>>(new Set());

  constructor() {
    effect((onCleanup) => {
      if (!this.orders.hasValue() || this.orders.isLoading()) {
        return;
      }
      const waiting = this.orders
        .value()
        .items.some(
          (order) =>
            order.refundStatus === 'PENDING' ||
            (this.retried().has(order.id) && order.refundStatus !== 'SUCCEEDED'),
        );
      if (waiting) {
        const timer = setTimeout(() => this.orders.reload(), REFUND_POLL_MS);
        onCleanup(() => clearTimeout(timer));
      }
    });
  }

  show(tab: OrderTab): void {
    this.selected.set(tab);
    this.page.set(0);
  }

  /** Looks in every state: who types a number rarely knows the state. */
  search(text: string): void {
    this.number.set(orderNumber(text));
    this.show(TABS[0]);
  }

  startCancelling(order: Order): void {
    this.refundToWallet.set(false);
    this.refundOutcome.set('SUCCESS');
    this.cancellingCheckout.set(order.checkoutId);
    this.cancellingId.set(order.id);
  }

  async cancel(order: Order): Promise<void> {
    await this.run(() =>
      this.api.cancelOrder(order.id, this.refundOutcome(), this.refundToWallet()),
    );
    this.cancellingId.set('');
  }

  async confirmReceived(order: Order): Promise<void> {
    await this.run(() => this.api.confirmReceived(order.id));
  }

  /** Puts the same items into the cart, with the prices of today. */
  async buyAgain(order: Order): Promise<void> {
    const added: string[] = [];
    const gone: string[] = [];
    this.reordered.set(null);
    await this.run(async () => {
      for (const item of order.items) {
        try {
          await this.api.addToCart(item.variantId, item.quantity);
          added.push(item.variantId);
        } catch (error) {
          if (!(error instanceof HttpErrorResponse && error.status === 404)) {
            throw error;
          }
          gone.push(item.productName);
        }
      }
      if (gone.length > 0) {
        this.reordered.set({ orderId: order.id, added, gone });
      } else {
        await this.router.navigate(['/cart'], { queryParams: { only: added.join() } });
      }
    });
  }

  async retryRefund(order: Order): Promise<void> {
    await this.run(async () => {
      await this.api.retryRefund(order.id, 'SUCCESS', crypto.randomUUID());
      this.retried.update((current) => new Set(current).add(order.id));
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.orders.reload();
    }
  }
}
