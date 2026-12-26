import { httpResource } from '@angular/common/http';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  linkedSignal,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { Carrier, Page, SellerOrder } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { formatDate, formatDateTime, inThailand } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { CARRIER_LABELS, cashToCollect } from '../checkout/order-status';

interface Parcel {
  readonly row: SellerOrder;
  readonly chosen: boolean;
  /** The customer paid for this one, so the shop cannot take another. */
  readonly fixed: boolean;
  readonly carrier: Carrier;
  readonly trackingNumber: string;
  /** Why it could not be sent. */
  readonly problem: string;
}

/** Many orders at once: print their labels, enter the tracking numbers and send them. */
@Component({
  selector: 'app-ship-orders-page',
  imports: [OnlyCharactersDirective, RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4 print:hidden">
      <div>
        <a
          i18n
          routerLink="/seller/orders"
          class="text-sm font-medium text-brand-primary hover:underline"
        >
          ← คำสั่งซื้อของร้าน
        </a>
        <h1 i18n class="mt-1 text-xl font-bold text-ink-primary">จัดส่งหลายรายการ</h1>
        <p i18n class="text-sm text-ink-muted">
          พิมพ์ใบปะหน้าก่อน แล้วใส่เลขพัสดุ วางเลขหลายบรรทัดในช่องแรกได้ ระบบจะเติมช่องถัดไปที่เลือกไว้ให้
        </p>
      </div>
      @if (notice()) {
        <p class="text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (orders.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(orders.error()) }}</p>
      } @else if (parcels().length > 0) {
        <form class="space-y-3 text-sm" (submit)="$event.preventDefault(); ship()">
          <div class="panel flex flex-wrap items-end gap-3">
            <label class="flex items-center gap-2 py-2 font-medium">
              <input
                type="checkbox"
                class="size-4 accent-brand-primary"
                [checked]="chosen().length === parcels().length"
                [indeterminate]="chosen().length > 0 && chosen().length < parcels().length"
                (change)="chooseAll($any($event.target).checked)"
              />
              <ng-container i18n>เลือกทั้งหมด</ng-container>
            </label>
            <label class="text-xs font-medium">
              <ng-container i18n>ขนส่งของรายการที่ร้านเลือกเองได้</ng-container>
              <select class="field-select mt-1" (change)="useCarrier($any($event.target).value)">
                @for (option of carriers; track option) {
                  <option [value]="option">{{ labels[option] }}</option>
                }
              </select>
            </label>
            <div class="ml-auto flex flex-wrap gap-2">
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="chosen().length === 0"
                (pressed)="print('LABELS')"
              >
                พิมพ์ใบปะหน้า ({{ chosen().length }})
              </app-shop-button>
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="chosen().length === 0"
                (pressed)="print('SLIPS')"
              >
                พิมพ์ใบแนบพัสดุ ({{ chosen().length }})
              </app-shop-button>
              <app-shop-button i18n type="submit" [disabled]="busy() || chosen().length === 0">
                จัดส่งที่เลือก ({{ chosen().length }})
              </app-shop-button>
            </div>
          </div>
          <ul class="space-y-2">
            @for (parcel of parcels(); track parcel.row.order.id) {
              @let order = parcel.row.order;
              <li class="panel flex flex-wrap items-start gap-3" data-testid="parcel">
                <label class="flex min-w-0 flex-1 basis-64 items-start gap-3">
                  <input
                    type="checkbox"
                    class="mt-1 size-4 shrink-0 accent-brand-primary"
                    [checked]="parcel.chosen"
                    (change)="change(order.id, { chosen: $any($event.target).checked })"
                  />
                  <span class="min-w-0">
                    <span class="font-mono font-semibold">{{ number(parcel) }}</span>
                    · {{ parcel.row.shipTo?.recipientName }}
                    <span class="block break-words text-ink-muted">{{ contents(parcel) }}</span>
                    @if (parcel.row.gift) {
                      <span i18n class="block text-xs font-medium text-brand-primary">
                        ของขวัญ · พิมพ์ใบแนบพัสดุใส่ในกล่องด้วย
                      </span>
                    }
                    @if (toCollect(order); as amount) {
                      <span i18n class="block text-xs font-medium text-brand-primary">
                        เก็บเงินปลายทาง {{ price(amount) }}
                      </span>
                    }
                    @if (order.delivery?.shipsOn; as day) {
                      <span i18n class="block text-xs font-medium text-brand-primary">
                        สั่งจอง · ร้านเริ่มส่ง {{ date(day) }}
                      </span>
                    }
                    @if (parcel.row.deadline; as deadline) {
                      <span i18n class="block text-xs text-ink-muted">
                        ต้องส่งภายใน {{ dateTime(deadline) }}
                      </span>
                    }
                  </span>
                </label>
                @if (parcel.fixed) {
                  <p class="py-2 text-xs font-medium sm:w-36">{{ labels[parcel.carrier] }}</p>
                } @else {
                  <select
                    class="field-select sm:w-36"
                    aria-label="บริษัทขนส่ง"
                    i18n-aria-label
                    (change)="change(order.id, { carrier: $any($event.target).value })"
                  >
                    @for (option of carriers; track option) {
                      <option [value]="option" [selected]="option === parcel.carrier">
                        {{ labels[option] }}
                      </option>
                    }
                  </select>
                }
                @if (parcel.carrier !== 'SHOP') {
                  <input
                    class="field-input min-w-0 flex-1 basis-48 font-mono uppercase"
                    appOnly="tracking"
                    data-tracking
                    minlength="6"
                    maxlength="30"
                    pattern="[A-Za-z0-9\\-]+"
                    autocomplete="off"
                    aria-label="เลขพัสดุ"
                    i18n-aria-label
                    placeholder="เลขพัสดุ"
                    i18n-placeholder
                    [required]="parcel.chosen"
                    [value]="parcel.trackingNumber"
                    (input)="change(order.id, { trackingNumber: $any($event.target).value })"
                    (paste)="paste($event, order.id)"
                    (keydown.enter)="next($event)"
                  />
                }
                @if (parcel.problem) {
                  <p class="w-full text-xs text-danger" role="alert">{{ parcel.problem }}</p>
                }
              </li>
            }
          </ul>
          @if (waiting() > 0) {
            <p i18n class="text-center text-xs text-ink-muted">
              ยังมีอีก {{ waiting() }} รายการ จะแสดงหลังจากส่งรายการเหล่านี้
            </p>
          }
        </form>
      } @else if (orders.hasValue()) {
        <p i18n class="panel text-center text-sm text-ink-muted">ไม่มีคำสั่งซื้อที่ต้องจัดส่ง</p>
      } @else {
        <app-skeleton shape="orders" [count]="3" />
      }
    </section>

    <!-- Four on a sheet of A4 -->
    <div class="hidden grid-cols-2 gap-4 text-sm print:grid">
      @for (parcel of chosen(); track parcel.row.order.id) {
        @if (printing() === 'SLIPS') {
          <article
            class="flex min-h-[12.5cm] break-inside-avoid flex-col gap-3 border-2 border-black p-4"
            data-testid="slip"
          >
            <header class="flex justify-between gap-2 border-b border-black pb-2">
              <p class="font-bold">{{ parcel.row.order.shopName }}</p>
              <p class="font-mono">{{ number(parcel) }}</p>
            </header>
            <p i18n>ถึง {{ parcel.row.shipTo?.recipientName }}</p>
            @if (parcel.row.gift?.message; as text) {
              <p class="text-base break-words whitespace-pre-line">{{ text }}</p>
            }
            <table class="w-full">
              <tbody>
                @for (item of parcel.row.order.items; track item.variantId) {
                  <tr class="border-t border-black align-top">
                    <td class="py-1 break-words">{{ item.productName }} {{ item.optionLabel }}</td>
                    <td class="py-1 pl-2 text-right whitespace-nowrap">× {{ item.quantity }}</td>
                    @if (!parcel.row.gift?.hidePrices) {
                      <td class="py-1 pl-2 text-right whitespace-nowrap">
                        {{ price(item.unitPrice * item.quantity - item.discount) }}
                      </td>
                    }
                  </tr>
                }
              </tbody>
            </table>
            @if (!parcel.row.gift?.hidePrices) {
              <p class="mt-auto border-t border-black pt-2 text-right font-bold">
                @if (toCollect(parcel.row.order); as amount) {
                  <ng-container i18n
                    >เก็บเงินปลายทาง {{ price(amount) }} (รวมค่าจัดส่งและส่วนลด)</ng-container
                  >
                } @else {
                  <ng-container i18n
                    >ชำระแล้ว {{ price(parcel.row.order.total) }} (รวมค่าจัดส่งและส่วนลด)</ng-container
                  >
                }
              </p>
            }
          </article>
        } @else if (parcel.row.shipTo; as shipTo) {
          <article
            class="flex min-h-[12.5cm] break-inside-avoid flex-col gap-3 border-2 border-black p-4"
            data-testid="label"
          >
            <header class="flex justify-between gap-2 border-b border-black pb-2">
              <p class="font-bold">{{ labels[parcel.carrier] }}</p>
              <p class="font-mono">{{ number(parcel) }}</p>
            </header>
            <p>
              <span i18n class="text-xs">ผู้ส่ง</span>
              <span class="block font-semibold">{{ parcel.row.order.shopName }}</span>
            </p>
            <div class="text-base">
              <p i18n class="text-xs">ผู้รับ</p>
              <p class="font-bold break-words">{{ shipTo.recipientName }}</p>
              <p>{{ shipTo.phone }}</p>
              <p class="break-words whitespace-pre-line">{{ shipTo.address }}</p>
            </div>
            @if (toCollect(parcel.row.order); as amount) {
              <p i18n class="border-2 border-black p-2 text-center text-lg font-bold">
                เก็บเงินปลายทาง {{ price(amount) }}
              </p>
            }
            <footer class="mt-auto border-t border-black pt-2 text-xs">
              @if (parcel.carrier !== 'SHOP' && parcel.trackingNumber) {
                <p class="font-mono text-base font-bold uppercase">{{ parcel.trackingNumber }}</p>
              }
              @if (parcel.row.gift) {
                <!-- Whoever gets it should not read on the outside what it is -->
                <p i18n>ของขวัญ</p>
              } @else {
                <p class="break-words">{{ contents(parcel) }}</p>
              }
            </footer>
          </article>
        }
      }
    </div>
  `,
})
export class ShipOrdersPageComponent {
  private readonly api = inject(SellerApi);
  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;

  readonly orders = httpResource<Page<SellerOrder>>(() => '/api/v1/seller/orders/to-ship');
  readonly parcels = linkedSignal<Page<SellerOrder> | undefined, readonly Parcel[]>({
    source: () => (this.orders.hasValue() ? this.orders.value() : undefined),
    computation: (page, previous) => {
      // What was typed stays when the list is loaded again
      const known = new Map(previous?.value.map((parcel) => [parcel.row.order.id, parcel]));
      return page
        ? page.items.map((row) => ({ ...(known.get(row.order.id) ?? toParcel(row)), row }))
        : (previous?.value ?? []);
    },
  });
  readonly chosen = computed(() => this.parcels().filter((parcel) => parcel.chosen));
  readonly waiting = computed(() =>
    this.orders.hasValue() ? this.orders.value().totalItems - this.parcels().length : 0,
  );
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly printing = signal<'LABELS' | 'SLIPS'>('LABELS');
  readonly carriers = Object.keys(CARRIER_LABELS) as Carrier[];
  readonly labels = CARRIER_LABELS;
  readonly message = problemMessage;
  readonly date = formatDate;
  readonly price = formatPrice;
  readonly toCollect = cashToCollect;
  readonly dateTime = formatDateTime;

  number({ row }: Parcel): string {
    return row.order.id.slice(0, 8).toUpperCase();
  }

  contents({ row }: Parcel): string {
    return row.order.items
      .map((item) => [item.productName, item.optionLabel, `× ${item.quantity}`].join(' '))
      .join(', ');
  }

  change(id: string, change: Partial<Parcel>): void {
    this.parcels.update((parcels) =>
      parcels.map((parcel) => (parcel.row.order.id === id ? { ...parcel, ...change } : parcel)),
    );
  }

  chooseAll(chosen: boolean): void {
    this.parcels.update((parcels) => parcels.map((parcel) => ({ ...parcel, chosen })));
  }

  useCarrier(carrier: Carrier): void {
    this.parcels.update((parcels) =>
      parcels.map((parcel) => (parcel.fixed ? parcel : { ...parcel, carrier })),
    );
  }

  /** Several numbers, like a column of a spreadsheet, go to this field and those of the next chosen orders. */
  paste(event: ClipboardEvent, id: string): void {
    const numbers = (event.clipboardData?.getData('text') ?? '').split(/\s+/).filter(Boolean);
    if (numbers.length < 2) {
      return;
    }
    event.preventDefault();
    let reached = false;
    this.parcels.update((parcels) =>
      parcels.map((parcel) => {
        const here = parcel.row.order.id === id;
        reached ||= here;
        return reached && parcel.carrier !== 'SHOP' && (here || parcel.chosen) && numbers.length > 0
          ? { ...parcel, trackingNumber: numbers.shift()!.slice(0, 30) }
          : parcel;
      }),
    );
  }

  /** Barcode scanners press Enter after each number. */
  next(event: Event): void {
    event.preventDefault();
    const fields = [...this.host.querySelectorAll<HTMLInputElement>('[data-tracking]')];
    fields[fields.indexOf(event.target as HTMLInputElement) + 1]?.focus();
  }

  print(what: 'LABELS' | 'SLIPS'): void {
    this.printing.set(what);
    afterNextRender(() => window.print(), { injector: this.injector });
  }

  /** One after the other. One that fails does not stop the rest, and stays in the list with the reason. */
  async ship(): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    let sent = 0;
    for (const { row, carrier, trackingNumber } of this.chosen()) {
      this.change(row.order.id, { problem: '' });
      try {
        await this.api.shipOrder(row.order.id, {
          carrier,
          trackingNumber: carrier === 'SHOP' ? null : trackingNumber.trim(),
        });
        sent++;
        this.parcels.update((parcels) => parcels.filter((parcel) => parcel.row !== row));
      } catch (error) {
        this.change(row.order.id, { problem: problemMessage(error) });
      }
    }
    this.notice.set($localize`จัดส่งแล้ว ${sent}:count: รายการ`);
    this.busy.set(false);
    this.orders.reload();
  }
}

function toParcel(row: SellerOrder): Parcel {
  const wanted = row.order.delivery?.carrier ?? 'OTHER';
  const shipsOn = row.order.delivery?.shipsOn;
  return {
    row,
    // The shop does not have everything of a pre-order yet
    chosen: !shipsOn || shipsOn <= inThailand(new Date().toISOString()).slice(0, 10),
    fixed: wanted !== 'OTHER',
    carrier: wanted === 'OTHER' ? 'THAILAND_POST' : wanted,
    trackingNumber: '',
    problem: '',
  };
}
