import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  OrderItem,
  OrderStatus,
  Page,
  SellerOrder,
  NewShipment,
  Units,
} from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { formatDateTime } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { ReasonFormComponent } from '../admin/reason-form.component';
import { OrderCardComponent } from '../checkout/order-card.component';
import { orderNumber } from '../checkout/order-number';
import { cashToCollect, returnAccepted, returnedQuantity } from '../checkout/order-status';
import { allUnits, UnitPickerComponent } from '../checkout/unit-picker.component';
import { ShipmentFormComponent } from './shipment-form.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-seller-orders-page',
  imports: [
    OrderCardComponent,
    ReasonFormComponent,
    RouterLink,
    ShipmentFormComponent,
    ShopButtonComponent,
    SkeletonComponent,
    UnitPickerComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div class="flex flex-wrap items-baseline justify-between gap-2">
        <h1 i18n class="text-xl font-bold text-ink-primary">คำสั่งซื้อของร้าน</h1>
        <a
          i18n
          routerLink="/seller/orders/ship"
          class="text-sm font-medium text-brand-primary hover:underline"
        >
          จัดส่งหลายรายการและพิมพ์ใบปะหน้า →
        </a>
      </div>
      <form
        class="flex flex-wrap gap-2"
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
        <select
          aria-label="สถานะคำสั่งซื้อ"
          i18n-aria-label
          class="field-select sm:w-56"
          (change)="filter($any($event.target).value)"
        >
          @for (option of statuses; track option.value) {
            <option [value]="option.value" [selected]="option.value === status()">
              {{ option.label }}
            </option>
          }
        </select>
      </form>
      @if (notice()) {
        <p class="text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }
      @if (orders.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(orders.error()) }}</p>
      } @else if (orders.hasValue()) {
        @for (row of orders.value().items; track row.order.id) {
          <app-order-card [order]="row.order">
            @if (row.shipTo; as shipTo) {
              <div class="mt-3 border-t border-border-subtle pt-3">
                <p i18n class="font-semibold">
                  จัดส่งถึง {{ shipTo.recipientName }} · {{ shipTo.phone }}
                </p>
                <p class="whitespace-pre-line text-ink-muted">{{ shipTo.address }}</p>
              </div>
            }
            @if (row.gift; as gift) {
              <div class="mt-2" data-testid="gift">
                <p class="font-semibold">
                  <ng-container i18n>ของขวัญ</ng-container>
                  @if (gift.hidePrices) {
                    <ng-container i18n>· ไม่แสดงราคาในใบแนบพัสดุ</ng-container>
                  }
                </p>
                <p class="break-words whitespace-pre-line text-ink-muted">{{ gift.message }}</p>
              </div>
            }
            @if (row.order.status === 'PAID') {
              <div class="mt-3 space-y-2 border-t border-border-subtle pt-3">
                <app-shipment-form
                  [chosen]="row.order.delivery?.carrier ?? null"
                  [busy]="busy()"
                  (confirmed)="ship(row, $event)"
                />
                <p class="text-xs text-danger">
                  @if (row.order.cash) {
                    <ng-container i18n
                      >ถ้าไม่จัดส่งภายใน {{ date(row.deadline) }} ระบบจะยกเลิกคำสั่งซื้อ</ng-container
                    >
                  } @else {
                    <ng-container i18n
                      >ถ้าไม่จัดส่งภายใน {{ date(row.deadline) }} ระบบจะยกเลิกและคืนเงินลูกค้า</ng-container
                    >
                  }
                </p>
              </div>
            } @else if (row.order.status === 'SHIPPED') {
              @if (correctingId() === row.order.id) {
                <app-shipment-form
                  class="mt-3"
                  [shipment]="row.order.shipment"
                  [chosen]="row.order.delivery?.carrier ?? null"
                  [busy]="busy()"
                  (confirmed)="correct(row, $event)"
                >
                  <app-shop-button i18n variant="secondary" (pressed)="correctingId.set('')">
                    ยกเลิก
                  </app-shop-button>
                </app-shipment-form>
              } @else {
                <button
                  i18n
                  type="button"
                  class="mt-1 text-xs font-medium text-brand-primary hover:underline"
                  (click)="correctingId.set(row.order.id)"
                >
                  แก้เลขพัสดุ
                </button>
              }
              @if (toCollect(row.order)) {
                <div class="mt-3">
                  <app-shop-button
                    i18n
                    variant="secondary"
                    [disabled]="busy()"
                    (pressed)="markNotAccepted(row)"
                  >
                    ลูกค้าไม่รับพัสดุ ได้ของคืนแล้ว
                  </app-shop-button>
                </div>
              }
              <p i18n class="mt-2 text-xs text-ink-muted">
                ถ้าลูกค้าไม่ยืนยัน ระบบจะปิดคำสั่งซื้อเป็นสำเร็จเมื่อ {{ date(row.deadline) }}
              </p>
            } @else if (row.order.status === 'EXCHANGE_REQUESTED') {
              @if (refusingId() === row.order.id) {
                <app-reason-form
                  class="mt-3"
                  warning="ลูกค้าจะเห็นข้อความนี้ และยังขอคืนเงินได้"
                  i18n-warning
                  confirmLabel="ไม่รับเปลี่ยน"
                  i18n-confirmLabel
                  placeholder="เหตุผลที่ไม่รับเปลี่ยน"
                  i18n-placeholder
                  [busy]="busy()"
                  (confirmed)="refuseExchange(row, $event)"
                  (cancelled)="refusingId.set('')"
                />
              } @else {
                <div class="mt-3 flex flex-wrap gap-2">
                  <app-shop-button
                    i18n
                    [disabled]="busy() || !row.order.exchange?.stockReserved"
                    (pressed)="acceptExchange(row)"
                  >
                    รับเปลี่ยนสินค้า
                  </app-shop-button>
                  <app-shop-button
                    i18n
                    variant="secondary"
                    (pressed)="refusingId.set(row.order.id)"
                  >
                    ไม่รับเปลี่ยน
                  </app-shop-button>
                </div>
              }
              @if (!row.order.exchange?.stockReserved) {
                <p i18n class="mt-2 text-xs text-ink-muted">
                  กำลังจองชิ้นใหม่จากสต็อก
                  <button
                    type="button"
                    class="font-medium text-brand-primary hover:underline"
                    (click)="orders.reload()"
                  >
                    โหลดใหม่
                  </button>
                </p>
              }
              <p i18n class="mt-2 text-xs text-danger">
                ถ้าไม่ตอบภายใน {{ date(row.deadline) }} คำขอจะหมดอายุและชิ้นใหม่กลับเข้าสต็อก
              </p>
            } @else if (row.order.status === 'EXCHANGE_ACCEPTED') {
              <div class="mt-3 space-y-2 border-t border-border-subtle pt-3">
                <p i18n class="font-semibold">ส่งชิ้นใหม่หลังจากได้ของคืนและตรวจสภาพแล้ว</p>
                <label class="flex items-start gap-2">
                  <input
                    #restockReturned
                    type="checkbox"
                    checked
                    class="mt-0.5 size-4 shrink-0 accent-brand-primary"
                  />
                  <span i18n>ชิ้นที่ลูกค้าส่งคืนยังขายได้ ใส่กลับเข้าสต็อก</span>
                </label>
                <app-shipment-form
                  [chosen]="row.order.delivery?.carrier ?? null"
                  [busy]="busy()"
                  (confirmed)="shipReplacement(row, $event, restockReturned.checked)"
                />
                <p i18n class="text-xs text-danger">
                  ถ้าไม่ส่งชิ้นใหม่ภายใน {{ date(row.deadline) }} การเปลี่ยนจะยกเลิก และลูกค้าขอคืนเงินได้
                </p>
              </div>
            } @else if (row.order.status === 'RETURN_REQUESTED') {
              @if (refusingId() === row.order.id) {
                <app-reason-form
                  class="mt-3"
                  warning="ผู้ดูแลระบบจะอ่านเหตุผลของทั้งสองฝ่ายแล้วตัดสิน ลูกค้าจะเห็นข้อความนี้"
                  i18n-warning
                  confirmLabel="ไม่รับคืน"
                  i18n-confirmLabel
                  placeholder="เหตุผลที่ไม่รับคืน"
                  i18n-placeholder
                  [busy]="busy()"
                  (confirmed)="refuseReturn(row, $event)"
                  (cancelled)="refusingId.set('')"
                />
              } @else {
                <div class="mt-3 flex flex-wrap gap-2">
                  <app-shop-button i18n [disabled]="busy()" (pressed)="acceptReturn(row)">
                    รับคืนและคืนเงิน
                    {{ price(row.order.returnRequest?.refundAmount ?? row.order.total) }}
                  </app-shop-button>
                  <app-shop-button
                    i18n
                    variant="secondary"
                    (pressed)="refusingId.set(row.order.id)"
                  >
                    ไม่รับคืน
                  </app-shop-button>
                </div>
              }
              <p i18n class="mt-2 text-xs text-danger">
                ถ้าไม่ตอบภายใน {{ date(row.deadline) }} ระบบจะคืนเงินให้ลูกค้าเอง
              </p>
              <p i18n class="text-xs text-ink-muted">
                สินค้าที่รับคืนไม่กลับเข้าสต็อกเอง ตรวจสภาพแล้วใส่กลับได้หลังจากกดรับคืน
              </p>
            }
            @if (row.order.returnRequest?.restockedAt) {
              <p i18n class="mt-2 text-xs text-ink-muted" data-testid="restocked">
                ใส่กลับเข้าสต็อกแล้ว {{ restocked(row) }} ชิ้น
              </p>
            } @else if (accepted(row.order)) {
              @if (restockingId() === row.order.id) {
                <form
                  class="mt-3 space-y-2 border-t border-border-subtle pt-3"
                  (submit)="$event.preventDefault(); restock(row)"
                >
                  <app-unit-picker
                    label="จำนวนที่ยังขายได้"
                    i18n-label
                    [items]="returnedItems(row)"
                    [units]="units()"
                    (unitsChange)="units.set($event)"
                  />
                  <p i18n class="text-xs text-ink-muted">
                    ทำได้ครั้งเดียวต่อคำสั่งซื้อ ชิ้นที่ไม่ใส่กลับจะไม่ถูกขายอีก
                  </p>
                  <div class="flex gap-2">
                    <app-shop-button i18n type="submit" [disabled]="busy() || units().length === 0">
                      ใส่กลับเข้าสต็อก
                    </app-shop-button>
                    <app-shop-button i18n variant="secondary" (pressed)="restockingId.set('')">
                      ยกเลิก
                    </app-shop-button>
                  </div>
                </form>
              } @else {
                <button
                  i18n
                  type="button"
                  class="mt-2 text-sm font-medium text-brand-primary hover:underline"
                  (click)="startRestocking(row)"
                >
                  ใส่สินค้าที่คืนกลับเข้าสต็อก
                </button>
              }
            }
          </app-order-card>
        } @empty {
          <p class="panel text-center text-sm text-ink-muted">
            @if (number()) {
              <ng-container i18n>ไม่พบคำสั่งซื้อที่ค้นหา</ng-container>
            } @else {
              <ng-container i18n>ไม่มีคำสั่งซื้อในสถานะนี้</ng-container>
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
  `,
})
export class SellerOrdersPageComponent {
  private readonly api = inject(SellerApi);

  readonly statuses: readonly { value: OrderStatus | ''; label: string }[] = [
    { value: 'PAID', label: $localize`ต้องจัดส่ง` },
    { value: 'SHIPPED', label: $localize`กำลังจัดส่ง` },
    { value: 'EXCHANGE_REQUESTED', label: $localize`ลูกค้าขอเปลี่ยนสินค้า` },
    { value: 'EXCHANGE_ACCEPTED', label: $localize`กำลังเปลี่ยนสินค้า` },
    { value: 'RETURN_REQUESTED', label: $localize`ลูกค้าขอคืนสินค้า` },
    { value: 'RETURN_DISPUTED', label: $localize`รอผู้ดูแลระบบตัดสิน` },
    { value: 'RETURNED', label: $localize`คืนสินค้าแล้ว` },
    { value: 'COMPLETED', label: $localize`สำเร็จ` },
    { value: 'CANCELLED', label: $localize`ยกเลิก` },
    { value: '', label: $localize`ทั้งหมด` },
  ];
  readonly status = signal<OrderStatus | ''>('PAID');
  readonly number = signal('');
  readonly page = signal(0);
  readonly orders = httpResource<Page<SellerOrder>>(() => {
    const status = this.status();
    return {
      url: '/api/v1/seller/orders',
      params: { page: this.page(), number: this.number(), ...(status && { status }) },
    };
  });
  readonly correctingId = signal('');
  readonly refusingId = signal('');
  readonly restockingId = signal('');
  /** What the seller wants to put back on sale. */
  readonly units = signal<readonly Units[]>([]);
  readonly accepted = returnAccepted;
  readonly toCollect = cashToCollect;
  readonly notice = signal('');
  readonly price = formatPrice;
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  filter(status: OrderStatus | ''): void {
    this.page.set(0);
    this.status.set(status);
  }

  /** Looks in every state: who types a number rarely knows the state. */
  search(text: string): void {
    this.number.set(orderNumber(text));
    this.filter(this.number() ? '' : 'PAID');
  }

  date(value: string | null): string {
    return value ? formatDateTime(value) : '';
  }

  ship(row: SellerOrder, shipment: NewShipment): Promise<void> {
    return this.run(() => this.api.shipOrder(row.order.id, shipment));
  }

  async correct(row: SellerOrder, shipment: NewShipment): Promise<void> {
    await this.run(() => this.api.correctShipment(row.order.id, shipment));
    this.correctingId.set('');
  }

  async markNotAccepted(row: SellerOrder): Promise<void> {
    if (!confirm($localize`ได้พัสดุคืนแล้วใช่หรือไม่? คำสั่งซื้อจะถูกยกเลิก และสินค้าทั้งหมดกลับเข้าสต็อก`)) {
      return;
    }
    await this.run(() => this.api.markNotAccepted(row.order.id));
    if (!this.error()) {
      this.notice.set($localize`ยกเลิกคำสั่งซื้อและใส่สินค้ากลับเข้าสต็อกแล้ว`);
    }
  }

  async acceptExchange(row: SellerOrder): Promise<void> {
    await this.run(() => this.api.acceptExchange(row.order.id));
    if (!this.error()) {
      this.filter('EXCHANGE_ACCEPTED');
      this.notice.set($localize`รับเปลี่ยนแล้ว รอลูกค้าส่งของคืน แล้วค่อยส่งชิ้นใหม่`);
    }
  }

  async refuseExchange(row: SellerOrder, reason: string): Promise<void> {
    await this.run(() => this.api.refuseExchange(row.order.id, reason));
    this.refusingId.set('');
  }

  shipReplacement(row: SellerOrder, shipment: NewShipment, restock: boolean): Promise<void> {
    return this.run(() => this.api.shipReplacement(row.order.id, shipment, restock));
  }

  async acceptReturn(row: SellerOrder): Promise<void> {
    await this.run(() => this.api.acceptReturn(row.order.id));
    if (!this.error()) {
      // It is in another state now, so it leaves the list
      this.filter('');
      this.notice.set($localize`รับคืนแล้ว เมื่อได้ของคืนและตรวจสภาพแล้ว ใส่กลับเข้าสต็อกได้จากคำสั่งซื้อนี้`);
    }
  }

  /** As they were bought, but only with the units that came back. */
  returnedItems({ order }: SellerOrder): readonly OrderItem[] {
    return order.items
      .map((item) => ({ ...item, quantity: returnedQuantity(order, item) }))
      .filter((item) => item.quantity > 0);
  }

  restocked({ order }: SellerOrder): number {
    return (order.returnRequest?.items ?? []).reduce((sum, item) => sum + item.restocked, 0);
  }

  startRestocking(row: SellerOrder): void {
    this.units.set(allUnits(this.returnedItems(row)));
    this.restockingId.set(row.order.id);
  }

  async restock(row: SellerOrder): Promise<void> {
    await this.run(() => this.api.restockReturn(row.order.id, this.units()));
    this.restockingId.set('');
  }

  async refuseReturn(row: SellerOrder, reason: string): Promise<void> {
    await this.run(() => this.api.refuseReturn(row.order.id, reason));
    this.refusingId.set('');
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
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
