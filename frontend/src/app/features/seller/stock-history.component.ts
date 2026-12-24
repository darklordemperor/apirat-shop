import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, input, signal } from '@angular/core';
import { Page, StockMovement } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const REASONS: Readonly<Record<StockMovement['reason'], string>> = {
  OPENED: $localize`สต็อกเริ่มต้น`,
  COUNTED: $localize`แก้จำนวนเอง`,
  SOLD: $localize`ขาย`,
  CANCELLED: $localize`คำสั่งซื้อถูกยกเลิก`,
  RETURNED: $localize`ลูกค้าคืนสินค้า`,
};

/** When, why and by whom the stock of a product changed. */
@Component({
  selector: 'app-stock-history',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <section class="panel" aria-labelledby="stock-history-heading">
      <h2 i18n id="stock-history-heading" class="font-bold">ประวัติสต็อก</h2>
      @if (movements.hasValue()) {
        <ul class="mt-2 divide-y divide-border-subtle text-sm">
          @for (item of movements.value().items; track $index) {
            <li class="flex justify-between gap-4 py-3" data-testid="stock-movement">
              <div class="min-w-0">
                <p class="font-medium">
                  {{ reasons[item.reason] }}
                  @if (item.orderId; as order) {
                    <span class="text-ink-muted">#{{ order.slice(0, 8).toUpperCase() }}</span>
                  }
                  @if (item.actorName) {
                    <span i18n class="text-ink-muted">โดย {{ item.actorName }}</span>
                  }
                </p>
                <p class="text-xs text-ink-muted">
                  {{ labels().get(item.variantId) ?? '' }} · {{ dateTime(item.changedAt) }}
                </p>
              </div>
              <div class="shrink-0 text-right">
                <p class="font-semibold">
                  {{ item.change > 0 ? '+' : '−'
                  }}{{ count(item.change > 0 ? item.change : -item.change) }}
                </p>
                <p i18n class="text-xs text-ink-muted">เหลือ {{ count(item.onHandAfter) }}</p>
              </div>
            </li>
          } @empty {
            <li i18n class="py-3 text-ink-muted">ยังไม่มีการเปลี่ยนแปลง</li>
          }
        </ul>
        @if (movements.value().totalPages > 1) {
          <div class="mt-3 flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ movements.value().totalPages }}</span>
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() + 1 >= movements.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
      } @else if (movements.error()) {
        <p class="mt-2 text-sm text-danger" role="alert">{{ message(movements.error()) }}</p>
      } @else {
        <app-skeleton class="mt-3" shape="lines" [count]="4" />
      }
    </section>
  `,
})
export class StockHistoryComponent {
  readonly productId = input.required<string>();
  /** What the variants are called now. Those that are gone have no name. */
  readonly labels = input.required<ReadonlyMap<string, string>>();

  readonly page = signal(0);
  readonly movements = httpResource<Page<StockMovement>>(() => ({
    url: '/api/v1/seller/inventory/history',
    params: { productId: this.productId(), page: this.page() },
  }));
  readonly reasons = REASONS;
  readonly dateTime = formatDateTime;
  readonly message = problemMessage;

  /** Something changed: shows it at the top. */
  reload(): void {
    this.page.set(0);
    this.movements.reload();
  }

  count(units: number): string {
    return units.toLocaleString('en-US');
  }
}
