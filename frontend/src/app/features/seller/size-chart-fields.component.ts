import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { SizeChart } from '../../core/api/api.models';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

/** As in catalog-service. */
const MAX_MEASURES = 8;
const MAX_SIZES = 20;

function replaced(values: readonly string[], index: number, value: string): readonly string[] {
  return values.map((other, i) => (i === index ? value : other));
}

type SizeRow = SizeChart['rows'][number];

/** The measures of every size: a table in which the seller also names the columns and the rows. */
@Component({
  selector: 'app-size-chart-fields',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    <div class="flex items-center justify-between gap-3">
      <div>
        <h2 i18n class="font-bold">ตารางไซซ์</h2>
        <p i18n class="text-xs text-ink-muted">
          ไม่บังคับ ช่วยให้ลูกค้าเลือกไซซ์ถูกตั้งแต่ครั้งแรก ช่องที่ไม่รู้ค่าเว้นว่างได้
        </p>
      </div>
      @if (chart()) {
        <button
          i18n
          type="button"
          class="shrink-0 text-sm font-medium text-danger hover:underline"
          (click)="chart.set(null)"
        >
          ลบตาราง
        </button>
      } @else {
        <app-shop-button i18n variant="secondary" (pressed)="start()">
          + เพิ่มตารางไซซ์
        </app-shop-button>
      }
    </div>
    @if (chart(); as current) {
      <div class="overflow-x-auto">
        <table class="border-separate border-spacing-1 text-sm">
          <thead>
            <tr>
              <th i18n scope="col" class="px-1 text-left text-xs">ไซซ์</th>
              @for (measure of current.measures; track $index; let column = $index) {
                <td>
                  <div class="flex items-center gap-1">
                    <input
                      class="field-input w-32"
                      required
                      maxlength="40"
                      placeholder="รอบอก (ซม.)"
                      i18n-placeholder
                      ariaLabel="ชื่อช่องวัดที่ {{ column + 1 }}"
                      i18n-ariaLabel
                      [value]="measure"
                      (input)="nameMeasure(column, $any($event.target).value)"
                    />
                    @if (current.measures.length > 1) {
                      <button
                        type="button"
                        class="size-8 shrink-0 text-danger"
                        ariaLabel="ลบช่องวัดที่ {{ column + 1 }}"
                        i18n-ariaLabel
                        (click)="removeMeasure(column)"
                      >
                        ×
                      </button>
                    }
                  </div>
                </td>
              }
            </tr>
          </thead>
          <tbody>
            @for (row of current.rows; track $index; let line = $index) {
              <tr>
                <td>
                  <input
                    class="field-input w-24"
                    required
                    maxlength="50"
                    placeholder="M"
                    ariaLabel="ชื่อไซซ์แถวที่ {{ line + 1 }}"
                    i18n-ariaLabel
                    [value]="row.size"
                    (input)="updateRow(line, { size: $any($event.target).value })"
                  />
                </td>
                @for (value of row.values; track $index; let column = $index) {
                  <td>
                    <input
                      class="field-input w-32"
                      maxlength="20"
                      ariaLabel="แถวที่ {{ line + 1 }} ช่องวัดที่ {{ column + 1 }}"
                      i18n-ariaLabel
                      [value]="value"
                      (input)="setValue(line, column, $any($event.target).value)"
                    />
                  </td>
                }
                <td>
                  @if (current.rows.length > 1) {
                    <button
                      type="button"
                      class="size-8 text-danger"
                      ariaLabel="ลบไซซ์แถวที่ {{ line + 1 }}"
                      i18n-ariaLabel
                      (click)="removeRow(line)"
                    >
                      ×
                    </button>
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>
      <div class="flex flex-wrap gap-2">
        <app-shop-button
          i18n
          variant="secondary"
          [disabled]="current.rows.length >= maxSizes"
          (pressed)="addRow()"
        >
          + เพิ่มไซซ์
        </app-shop-button>
        <app-shop-button
          i18n
          variant="secondary"
          [disabled]="current.measures.length >= maxMeasures"
          (pressed)="addMeasure()"
        >
          + เพิ่มช่องวัด
        </app-shop-button>
      </div>
    }
  `,
})
export class SizeChartFieldsComponent {
  /** Null without one. */
  readonly chart = model.required<SizeChart | null>();
  /** What customers can choose from already: the rows to start with. */
  readonly sizes = input<readonly string[]>([]);
  readonly maxMeasures = MAX_MEASURES;
  readonly maxSizes = MAX_SIZES;

  start(): void {
    const sizes = this.sizes().length ? this.sizes().slice(0, MAX_SIZES) : [''];
    this.chart.set({ measures: [''], rows: sizes.map((size) => ({ size, values: [''] })) });
  }

  addMeasure(): void {
    this.change(
      (measures) => [...measures, ''],
      (row) => ({ ...row, values: [...row.values, ''] }),
    );
  }

  nameMeasure(column: number, name: string): void {
    this.change((measures) => replaced(measures, column, name));
  }

  removeMeasure(column: number): void {
    const without = (values: readonly string[]) => values.filter((_, i) => i !== column);
    this.change(without, (row) => ({ ...row, values: without(row.values) }));
  }

  addRow(): void {
    this.changeRows((rows) => [
      ...rows,
      { size: '', values: (this.chart()?.measures ?? []).map(() => '') },
    ]);
  }

  updateRow(line: number, change: Partial<SizeRow>): void {
    this.changeRows((rows) => rows.map((row, i) => (i === line ? { ...row, ...change } : row)));
  }

  setValue(line: number, column: number, value: string): void {
    this.changeRows((rows) =>
      rows.map((row, i) =>
        i === line ? { ...row, values: replaced(row.values, column, value) } : row,
      ),
    );
  }

  removeRow(line: number): void {
    this.changeRows((rows) => rows.filter((_, i) => i !== line));
  }

  private change(
    measures: (current: readonly string[]) => readonly string[],
    row: (current: SizeRow) => SizeRow = (current) => current,
  ): void {
    this.chart.update(
      (chart) => chart && { measures: measures(chart.measures), rows: chart.rows.map(row) },
    );
  }

  private changeRows(rows: (current: readonly SizeRow[]) => readonly SizeRow[]): void {
    this.chart.update((chart) => chart && { ...chart, rows: rows(chart.rows) });
  }
}
