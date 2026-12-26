import { ChangeDetectionStrategy, Component, computed, input, linkedSignal } from '@angular/core';
import { SalesDay } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { LOCALE } from '../../core/language';

const COMPACT = new Intl.NumberFormat('en-US', { notation: 'compact' });

/** One column per day. Every value is also in the table below the chart. */
@Component({
  selector: 'app-sales-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <div class="flex gap-2">
      <div
        aria-hidden="true"
        class="flex h-40 flex-col justify-between text-right text-xs text-ink-muted tabular-nums"
      >
        <span class="-translate-y-1/2">{{ tick(top()) }}</span>
        <span>{{ tick(top() / 2) }}</span>
        <span class="translate-y-1/2">0</span>
      </div>
      <div class="min-w-0 flex-1">
        <div
          class="relative h-40 border-b border-border-subtle focus-visible:outline-2 focus-visible:outline-brand-primary"
          role="img"
          tabindex="0"
          ariaLabel="กราฟยอดขายรายวัน {{ shown() ? summary(shown()!) : '' }}"
          i18n-ariaLabel
          (keydown.arrowLeft)="$event.preventDefault(); step(-1)"
          (keydown.arrowRight)="$event.preventDefault(); step(1)"
          (pointerleave)="selected.set(null)"
          (blur)="selected.set(null)"
        >
          <div class="absolute inset-x-0 top-0 border-t border-border-subtle"></div>
          <div class="absolute inset-x-0 top-1/2 border-t border-border-subtle"></div>
          <div class="absolute inset-0 flex">
            @for (day of days(); track day.date; let i = $index) {
              <div
                class="flex h-full min-w-0 flex-1 items-end justify-center px-px"
                (pointerenter)="selected.set(i)"
              >
                <div
                  data-testid="sales-column"
                  class="w-full max-w-6 rounded-t"
                  [class]="selected() === i ? 'bg-brand-primary' : 'bg-brand-primary/85'"
                  [style.height.%]="(day.sales / top()) * 100"
                ></div>
              </div>
            }
          </div>
          @if (shown(); as day) {
            <div
              class="pointer-events-none absolute -top-2 z-10 -translate-y-full rounded-lg border border-border-subtle bg-surface-card px-3 py-2 text-xs whitespace-nowrap shadow-sm"
              [style.left.%]="onLeftHalf() ? position() : null"
              [style.right.%]="onLeftHalf() ? null : 100 - position()"
            >
              <p class="text-sm font-bold text-ink-primary">{{ price(day.sales) }}</p>
              <p i18n class="text-ink-muted">{{ date(day) }} · {{ day.orders }} คำสั่งซื้อ</p>
            </div>
          }
        </div>
        <div aria-hidden="true" class="mt-1 flex justify-between text-xs text-ink-muted">
          <span>{{ date(days()[0]) }}</span>
          <span>{{ date(days()[days().length - 1]) }}</span>
        </div>
      </div>
    </div>
    <details class="mt-3 text-sm">
      <summary i18n class="cursor-pointer font-medium text-brand-primary">ดูเป็นตาราง</summary>
      <div class="mt-2 max-h-64 overflow-y-auto">
        <table class="w-full tabular-nums">
          <thead class="text-left text-xs text-ink-muted">
            <tr>
              <th i18n class="py-1 font-medium" scope="col">วันที่</th>
              <th i18n class="py-1 text-right font-medium" scope="col">คำสั่งซื้อ</th>
              <th i18n class="py-1 text-right font-medium" scope="col">ยอดขาย</th>
            </tr>
          </thead>
          <tbody>
            @for (day of newestFirst(); track day.date) {
              <tr class="border-t border-border-subtle">
                <td class="py-1">{{ date(day) }}</td>
                <td class="py-1 text-right">{{ day.orders }}</td>
                <td class="py-1 text-right">{{ price(day.sales) }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    </details>
  `,
})
export class SalesChartComponent {
  readonly days = input.required<readonly SalesDay[]>();

  /** Index of the day under the pointer or picked with the arrow keys. */
  readonly selected = linkedSignal<readonly SalesDay[], number | null>({
    source: this.days,
    computation: () => null,
  });
  readonly shown = computed(() => this.days()[this.selected() ?? -1]);
  readonly newestFirst = computed(() => [...this.days()].reverse());
  readonly top = computed(() => axisTop(Math.max(...this.days().map((day) => day.sales))));
  /** Middle of the selected column, in percent of the width. */
  readonly position = computed(() => (((this.selected() ?? 0) + 0.5) / this.days().length) * 100);
  readonly onLeftHalf = computed(() => this.position() < 50);

  readonly price = formatPrice;

  step(by: number): void {
    const last = this.days().length - 1;
    this.selected.update((index) => Math.min(last, Math.max(0, (index ?? last + 1) + by)));
  }

  tick(value: number): string {
    return this.top() < 10_000 ? value.toLocaleString('en-US') : COMPACT.format(value);
  }

  date(day: SalesDay): string {
    return new Date(day.date).toLocaleDateString(LOCALE, {
      day: 'numeric',
      month: 'short',
      timeZone: 'UTC',
    });
  }

  summary(day: SalesDay): string {
    return $localize`${this.date(day)}\: ${this.price(day.sales)}, ${day.orders} คำสั่งซื้อ`;
  }
}

/** The next of 10, 20, 50, 100, 200, … so that the lines of the chart have round numbers. */
export function axisTop(highest: number): number {
  const power = 10 ** Math.floor(Math.log10(Math.max(highest, 10)));
  return power * ([1, 2, 5].find((factor) => factor * power >= highest) ?? 10);
}
