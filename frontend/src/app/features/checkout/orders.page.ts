import { NgTemplateOutlet } from '@angular/common';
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
import { NewShipment, Order, OrderStatus, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { LiveUpdates } from '../../core/live-updates';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { ShipmentFormComponent } from '../seller/shipment-form.component';
import { ExchangeChoice, ExchangeFormComponent } from './exchange-form.component';
import { OrderCardComponent } from './order-card.component';
import { orderNumber } from './order-number';
import { canExchange, returnAccepted, wasPaid } from './order-status';
import { RefundChoice, RefundFormComponent } from './refund-form.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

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
  { label: $localize`ทั้งหมด`, statuses: [] },
  { label: $localize`รอชำระเงิน`, statuses: ['PENDING_STOCK', 'PENDING_PAYMENT'] },
  { label: $localize`รอจัดส่ง`, statuses: ['PAID'] },
  { label: $localize`กำลังจัดส่ง`, statuses: ['SHIPPED'] },
  { label: $localize`สำเร็จ`, statuses: ['COMPLETED'] },
  {
    label: $localize`คืนหรือเปลี่ยนสินค้า`,
    statuses: [
      'EXCHANGE_REQUESTED',
      'EXCHANGE_ACCEPTED',
      'RETURN_REQUESTED',
      'RETURN_DISPUTED',
      'RETURNED',
    ],
  },
  { label: $localize`ยกเลิก`, statuses: ['CANCELLED'] },
];

@Component({
  selector: 'app-orders-page',
  imports: [
    ExchangeFormComponent,
    NgTemplateOutlet,
    OrderCardComponent,
    RefundFormComponent,
    RouterLink,
    ShipmentFormComponent,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">คำสั่งซื้อของฉัน</h1>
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
          i18n-aria-label
          placeholder="เลขที่คำสั่งซื้อ เช่น A1B2C3D4"
          i18n-placeholder
        />
        <app-shop-button i18n type="submit" variant="secondary">ค้นหา</app-shop-button>
      </form>
      <nav
        aria-label="สถานะคำสั่งซื้อ"
        i18n-aria-label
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
            <a i18n [routerLink]="['/messages', order.shopId]" [class]="linkClass + ' mr-4'"
              >แชตกับร้าน</a
            >
            @switch (order.status) {
              @case ('PENDING_STOCK') {
                <a i18n [routerLink]="['/checkout', order.checkoutId]" [class]="linkClass">
                  ดูการสั่งซื้อ →
                </a>
              }
              @case ('PENDING_PAYMENT') {
                <a i18n [routerLink]="['/checkout', order.checkoutId]" [class]="linkClass">
                  ไปชำระเงิน →
                </a>
              }
              @case ('PAID') {
                @if (order.cash) {
                  <button
                    i18n
                    type="button"
                    class="mt-2 font-medium text-danger hover:underline"
                    [disabled]="busy()"
                    (click)="cancelUnpaid(order)"
                  >
                    ยกเลิกคำสั่งซื้อ
                  </button>
                } @else if (refundingId() === order.id) {
                  <app-refund-form
                    confirmLabel="ยืนยันยกเลิก"
                    i18n-confirmLabel
                    dismissLabel="ไม่ยกเลิก"
                    i18n-dismissLabel
                    [checkoutId]="order.checkoutId"
                    [busy]="busy()"
                    (confirmed)="cancel(order, $event)"
                    (dismissed)="refundingId.set('')"
                  />
                } @else {
                  <button
                    i18n
                    type="button"
                    class="mt-2 font-medium text-danger hover:underline"
                    (click)="refundingId.set(order.id)"
                  >
                    ยกเลิกและขอคืนเงิน
                  </button>
                }
              }
              @case ('SHIPPED') {
                <div class="mt-3">
                  <app-shop-button i18n [disabled]="busy()" (pressed)="confirmReceived(order)">
                    ได้รับสินค้าแล้ว
                  </app-shop-button>
                  <p i18n class="mt-2 text-xs text-ink-muted">
                    ถ้าสินค้ามีปัญหา ให้ขอคืนก่อนกดได้รับสินค้าแล้ว หลังจากนั้นหรือครบ 7 วันนับจากวันจัดส่งจะขอคืนไม่ได้
                  </p>
                </div>
                @if (refundingId() === order.id) {
                  <app-refund-form
                    confirmLabel="ส่งคำขอคืนสินค้า"
                    i18n-confirmLabel
                    dismissLabel="ไม่คืน"
                    i18n-dismissLabel
                    [returnable]="order.items"
                    [paidInCash]="order.cash !== null"
                    [checkoutId]="order.checkoutId"
                    [busy]="busy()"
                    (confirmed)="requestReturn(order, $event)"
                    (dismissed)="refundingId.set('')"
                  />
                } @else if (exchangingId() === order.id) {
                  <app-exchange-form
                    [order]="order"
                    [busy]="busy()"
                    (confirmed)="requestExchange(order, $event)"
                    (dismissed)="exchangingId.set('')"
                  />
                } @else {
                  <div class="mt-2 flex flex-wrap gap-x-6 gap-y-2">
                    @if (exchangeable(order)) {
                      <button
                        i18n
                        type="button"
                        class="font-medium text-brand-primary hover:underline"
                        (click)="exchangingId.set(order.id)"
                      >
                        ขอเปลี่ยนไซซ์หรือแบบ
                      </button>
                    }
                    <button
                      i18n
                      type="button"
                      class="font-medium text-danger hover:underline"
                      (click)="refundingId.set(order.id)"
                    >
                      ขอคืนสินค้า
                    </button>
                  </div>
                }
              }
              @case ('EXCHANGE_REQUESTED') {
                <p i18n class="mt-2 text-xs text-ink-muted">
                  ถ้าร้านไม่ตอบภายใน 7 วัน คำขอจะหมดอายุ แล้วคุณขอคืนสินค้าแทนได้
                </p>
                <div class="mt-3">
                  <app-shop-button
                    i18n
                    variant="secondary"
                    [disabled]="busy()"
                    (pressed)="confirmReceived(order)"
                  >
                    ไม่เปลี่ยนแล้ว ยืนยันรับสินค้า
                  </app-shop-button>
                </div>
              }
              @case ('EXCHANGE_ACCEPTED') {
                <div class="mt-3 space-y-2 border-t border-border-subtle pt-3">
                  <p i18n class="text-xs text-ink-muted">
                    ส่งสินค้าคืนร้านแล้วใส่เลขพัสดุไว้ เมื่อร้านได้รับและตรวจแล้วจะส่งชิ้นใหม่ให้ ถ้าร้านไม่ส่งภายใน 14 วัน
                    คุณขอคืนสินค้าแทนได้
                  </p>
                  @if (!order.exchange?.shipment) {
                    <app-shipment-form
                      [returning]="true"
                      [busy]="busy()"
                      (confirmed)="sendBackForExchange(order, $event)"
                    />
                  }
                </div>
              }
              @case ('RETURN_REQUESTED')
              @case ('RETURN_DISPUTED') {
                <p class="mt-2 text-xs text-ink-muted">
                  @if (order.status === 'RETURN_REQUESTED') {
                    <ng-container i18n>ถ้าร้านไม่ตอบภายใน 7 วัน ระบบจะคืนเงินให้คุณเอง</ng-container>
                  } @else {
                    <ng-container i18n>ผู้ดูแลระบบจะอ่านเหตุผลของทั้งสองฝ่ายแล้วตัดสิน</ng-container>
                  }
                </p>
                <div class="mt-3">
                  <app-shop-button
                    i18n
                    variant="secondary"
                    [disabled]="busy()"
                    (pressed)="confirmReceived(order)"
                  >
                    ไม่คืนแล้ว ยืนยันรับสินค้า
                  </app-shop-button>
                </div>
              }
              @case ('COMPLETED') {
                @if (refundIsStuck(order)) {
                  <ng-container
                    [ngTemplateOutlet]="stuckRefund"
                    [ngTemplateOutletContext]="{ order }"
                  />
                }
                <a i18n [routerLink]="['/orders', order.id, 'review']" [class]="linkClass">
                  รีวิวสินค้า →
                </a>
              }
              @case ('RETURNED')
              @case ('CANCELLED') {
                @if (refundIsStuck(order)) {
                  <ng-container
                    [ngTemplateOutlet]="stuckRefund"
                    [ngTemplateOutletContext]="{ order }"
                  />
                }
              }
            }
            @if (accepted(order) && !order.returnRequest?.shipment) {
              <div class="mt-3 space-y-2 border-t border-border-subtle pt-3">
                <p i18n class="text-xs text-ink-muted">
                  ส่งสินค้าคืนร้านแล้วใส่เลขพัสดุไว้ คุณและร้านจะเห็นว่าพัสดุถึงไหนแล้ว
                </p>
                <app-shipment-form
                  [returning]="true"
                  [busy]="busy()"
                  (confirmed)="sendBack(order, $event)"
                />
              </div>
            }
            @if (order.status !== 'PENDING_STOCK' && order.status !== 'PENDING_PAYMENT') {
              <div class="mt-3 flex flex-wrap items-center gap-4">
                <app-shop-button
                  i18n
                  variant="secondary"
                  [disabled]="busy()"
                  (pressed)="buyAgain(order)"
                >
                  ซื้ออีกครั้ง
                </app-shop-button>
                @if (paid(order)) {
                  <a
                    i18n
                    [routerLink]="['/orders', order.id, 'receipt']"
                    class="font-medium text-brand-primary hover:underline"
                    >ใบเสร็จ</a
                  >
                }
                @if (order.status === 'COMPLETED') {
                  <a
                    i18n
                    [routerLink]="['/orders', order.id, 'tax-invoice']"
                    class="font-medium text-brand-primary hover:underline"
                    >ใบกำกับภาษี</a
                  >
                }
              </div>
            }
            @if (reordered(); as result) {
              @if (result.orderId === order.id) {
                <div class="mt-3 text-sm" role="status">
                  <p i18n>ไม่ได้ขายแล้ว: {{ result.gone.join(', ') }}</p>
                  @if (result.added.length > 0) {
                    <a
                      i18n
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
            @if (filtered()) {
              <ng-container i18n>ไม่พบคำสั่งซื้อที่ค้นหา</ng-container>
            } @else {
              <ng-container i18n>ยังไม่มีคำสั่งซื้อ</ng-container>
            }
          </p>
        }
        @if (orders.value().totalPages > 1 || page() > 0) {
          <div class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ orders.value().totalPages }}</span>
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() + 1 >= orders.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
      } @else {
        <app-skeleton shape="orders" [count]="3" />
      }
    </section>

    <ng-template #stuckRefund let-order="order">
      <div class="mt-3">
        <app-shop-button
          i18n
          variant="secondary"
          [disabled]="busy()"
          (pressed)="retryRefund(order)"
        >
          ขอคืนเงินอีกครั้ง
        </app-shop-button>
        <p i18n class="mt-2 text-xs text-ink-muted">ระบบจะลองคืนเงินให้เองเป็นระยะ หรือกดลองตอนนี้ได้</p>
      </div>
    </ng-template>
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
  /** The order whose cancellation or return is being filled in. */
  readonly refundingId = signal('');
  /** The order for which the customer chooses another variant. */
  readonly exchangingId = signal('');
  readonly paid = wasPaid;
  readonly accepted = returnAccepted;
  readonly reordered = signal<Reordered | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly linkClass = 'mt-2 inline-block text-sm font-semibold text-brand-primary hover:underline';
  /** Refunds asked for again here: order-service hears about the result a moment later. */
  private readonly retried = signal<ReadonlySet<string>>(new Set());

  constructor() {
    // Nearly every notification is about an order
    inject(LiveUpdates).listen((event) => {
      if (event?.kind === 'notification') {
        this.orders.reload();
      }
    });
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

  refundIsStuck(order: Order): boolean {
    return order.refundStatus === 'FAILED' || order.refundStatus === 'PROCESSING';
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

  async cancel(order: Order, choice: RefundChoice): Promise<void> {
    await this.run(() => this.api.cancelOrder(order.id, choice.outcome, choice.toWallet));
    this.refundingId.set('');
  }

  /** Nobody paid yet, so there is no refund to ask about. */
  async cancelUnpaid(order: Order): Promise<void> {
    if (confirm($localize`ยกเลิกคำสั่งซื้อนี้ใช่หรือไม่?`)) {
      await this.run(() => this.api.cancelOrder(order.id, 'SUCCESS', false));
    }
  }

  async requestReturn(order: Order, choice: RefundChoice): Promise<void> {
    await this.run(() =>
      this.api.requestReturn(
        order.id,
        choice.units,
        choice.reason,
        choice.outcome,
        choice.toWallet,
      ),
    );
    this.refundingId.set('');
  }

  /** Only between variants of a product. */
  exchangeable(order: Order): boolean {
    return canExchange(order) && order.items.some((item) => item.optionLabel);
  }

  async requestExchange(order: Order, choice: ExchangeChoice): Promise<void> {
    await this.run(() =>
      this.api.requestExchange(
        order.id,
        choice.variantId,
        choice.replacementVariantId,
        choice.reason,
      ),
    );
    if (!this.error()) {
      this.exchangingId.set('');
    }
  }

  async sendBackForExchange(order: Order, shipment: NewShipment): Promise<void> {
    await this.run(() => this.api.sendBackForExchange(order.id, shipment));
  }

  async sendBack(order: Order, shipment: NewShipment): Promise<void> {
    await this.run(() => this.api.sendBack(order.id, shipment));
  }

  async confirmReceived(order: Order): Promise<void> {
    await this.run(async () => {
      await this.api.confirmReceived(order.id);
      await this.router.navigate(['/orders', order.id, 'review']);
    });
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
