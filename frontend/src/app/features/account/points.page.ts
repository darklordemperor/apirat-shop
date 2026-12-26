import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { PointsAccount } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatDate, formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const KIND_LABELS: Readonly<Record<PointsAccount['entries'][number]['kind'], string>> = {
  EARNED: $localize`ได้จากการซื้อ`,
  RETURNED: $localize`ได้คืนจากการยกเลิกหรือคืนสินค้า`,
  USED: $localize`ใช้เป็นส่วนลด`,
  EXPIRED: $localize`หมดอายุ`,
};

@Component({
  selector: 'app-points-page',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">แต้มสะสม</h1>
      @if (account.error()) {
        <div class="panel text-sm" role="alert">
          <p class="mb-3 text-danger">{{ message(account.error()) }}</p>
          <app-shop-button i18n variant="secondary" (pressed)="account.reload()">
            ลองใหม่
          </app-shop-button>
        </div>
      } @else if (account.hasValue()) {
        <div class="panel text-sm">
          <p class="text-3xl font-bold text-brand-primary" data-testid="points-balance">
            <ng-container i18n>{{ number(account.value().balance) }} แต้ม</ng-container>
          </p>
          @if (account.value().expiring; as next) {
            <p i18n class="mt-1">{{ number(next.points) }} แต้มจะหมดอายุหลัง {{ date(next.at) }}</p>
          }
          <p i18n class="mt-3 text-ink-muted">
            จ่ายค่าสินค้าทุก ฿100 ได้ 1 แต้มเมื่อได้รับสินค้า ใช้แทนเงินได้แต้มละ ฿1 ไม่เกินครึ่งหนึ่งของค่าสินค้า แต้มมีอายุ 1 ปี
          </p>
        </div>
        <h2 i18n class="font-bold">ประวัติล่าสุด</h2>
        <ul class="panel divide-y divide-border-subtle text-sm">
          @for (entry of account.value().entries; track $index) {
            <li class="flex items-start justify-between gap-3 py-2" data-testid="points-entry">
              <div class="min-w-0">
                <p class="font-medium">{{ labels[entry.kind] }}</p>
                <p class="text-xs text-ink-muted">
                  {{ dateTime(entry.at) }}
                  @if (entry.orderId; as id) {
                    <ng-container i18n>· คำสั่งซื้อ {{ id.slice(0, 8).toUpperCase() }}</ng-container>
                  }
                </p>
              </div>
              <span class="shrink-0 font-semibold" [class.text-ink-muted]="entry.points < 0">
                {{ entry.points > 0 ? '+' : '−' }}{{ number(abs(entry.points)) }}
              </span>
            </li>
          } @empty {
            <li i18n class="py-2 text-ink-muted">ยังไม่มีแต้ม แต้มแรกจะมาเมื่อคุณได้รับสินค้า</li>
          }
        </ul>
      } @else {
        <app-skeleton shape="rows" [count]="3" />
      }
    </section>
  `,
})
export class PointsPageComponent {
  readonly account = httpResource<PointsAccount>(() => '/api/v1/points');
  readonly labels = KIND_LABELS;
  readonly message = problemMessage;
  readonly date = formatDate;
  readonly dateTime = formatDateTime;
  readonly abs = Math.abs;

  number(points: number): string {
    return points.toLocaleString('en-US');
  }
}
