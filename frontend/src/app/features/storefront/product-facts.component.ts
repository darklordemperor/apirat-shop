import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { SizeChart, Spec } from '../../core/api/api.models';

/** What the shop filled in about the product, besides its description. */
@Component({
  selector: 'app-product-facts',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-5 text-sm empty:hidden' },
  template: `
    @if (specs().length) {
      <section>
        <h2 i18n class="font-bold text-ink-primary">ข้อมูลจำเพาะ</h2>
        <dl class="mt-2 max-w-2xl divide-y divide-border-subtle" data-testid="specs">
          @for (spec of specs(); track spec.name) {
            <div class="grid grid-cols-[minmax(6rem,1fr)_2fr] gap-3 py-2">
              <dt class="text-ink-muted">{{ spec.name }}</dt>
              <dd class="wrap-anywhere text-ink-primary">{{ spec.value }}</dd>
            </div>
          }
        </dl>
      </section>
    }
    @if (sizeChart(); as chart) {
      <section>
        <h2 i18n class="font-bold text-ink-primary">ตารางไซซ์</h2>
        <!-- With many measures it is reached by scrolling, also with the keyboard -->
        <div
          class="mt-2 w-fit max-w-full overflow-x-auto rounded-xl border border-border-subtle"
          tabindex="0"
          role="region"
          aria-label="ตารางไซซ์"
          i18n-aria-label
        >
          <table class="border-collapse text-left" data-testid="size-chart">
            <thead>
              <tr>
                <th i18n scope="col" class="sticky left-0 bg-surface-card px-4 py-2">ไซซ์</th>
                @for (measure of chart.measures; track measure) {
                  <th scope="col" class="px-4 py-2 font-medium whitespace-nowrap text-ink-muted">
                    {{ measure }}
                  </th>
                }
              </tr>
            </thead>
            <tbody>
              @for (row of chart.rows; track row.size) {
                <tr class="border-t border-border-subtle">
                  <th scope="row" class="sticky left-0 bg-surface-card px-4 py-2 whitespace-nowrap">
                    {{ row.size }}
                  </th>
                  @for (value of row.values; track $index) {
                    <td class="px-4 py-2 whitespace-nowrap">{{ value || '–' }}</td>
                  }
                </tr>
              }
            </tbody>
          </table>
        </div>
      </section>
    }
  `,
})
export class ProductFactsComponent {
  readonly specs = input.required<readonly Spec[]>();
  readonly sizeChart = input.required<SizeChart | null>();
}
