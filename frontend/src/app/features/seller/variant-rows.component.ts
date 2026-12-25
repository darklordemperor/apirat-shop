import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { VariantEdit, VariantRow } from './variant-matrix';

/** The SKU and the prices of every variant. */
@Component({
  selector: 'app-variant-rows',
  imports: [OnlyCharactersDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    @for (row of rows(); track row.key) {
      <div
        data-testid="variant-row"
        class="grid grid-cols-2 items-center gap-2 border-t border-border-subtle pt-3"
        [class]="onSale() ? 'sm:grid-cols-[1.5fr_2fr_1fr_1fr]' : 'sm:grid-cols-[1.5fr_2fr_1fr]'"
      >
        @if (row.optionValues.length > 0) {
          <label class="col-span-2 flex items-center gap-2 text-sm font-medium sm:col-span-1">
            <input
              type="checkbox"
              class="accent-brand-primary"
              [checked]="row.enabled"
              (change)="changed.emit({ row, change: { enabled: $any($event.target).checked } })"
            />
            {{ row.optionValues.join(' / ') }}
          </label>
        } @else {
          <span i18n class="col-span-2 text-sm font-medium sm:col-span-1">แบบมาตรฐาน</span>
        }
        <input
          appOnly="sku"
          class="field-input"
          placeholder="SKU เช่น MUG-RED"
          i18n-placeholder
          maxlength="64"
          [attr.aria-label]="'SKU ' + row.optionValues.join(' / ')"
          [required]="row.enabled"
          [disabled]="!row.enabled"
          [value]="row.sku"
          (input)="changed.emit({ row, change: { sku: $any($event.target).value } })"
        />
        <input
          appOnly="decimal"
          class="field-input"
          type="number"
          min="0.01"
          max="999999999.99"
          step="0.01"
          placeholder="ราคา (บาท)"
          i18n-placeholder
          ariaLabel="ราคา {{ row.optionValues.join(' / ') }}"
          i18n-ariaLabel
          [required]="row.enabled"
          [disabled]="!row.enabled"
          [value]="row.price"
          (input)="changed.emit({ row, change: { price: $any($event.target).value } })"
        />
        @if (onSale()) {
          <input
            appOnly="decimal"
            class="field-input col-start-2 sm:col-start-auto"
            type="number"
            min="0.01"
            max="999999999.99"
            step="0.01"
            placeholder="ราคาลด (บาท)"
            i18n-placeholder
            ariaLabel="ราคาลด {{ row.optionValues.join(' / ') }}"
            i18n-ariaLabel
            [disabled]="!row.enabled"
            [value]="row.salePrice"
            (input)="changed.emit({ row, change: { salePrice: $any($event.target).value } })"
          />
        }
      </div>
    }
  `,
})
export class VariantRowsComponent {
  readonly rows = input.required<readonly VariantRow[]>();
  readonly onSale = input.required<boolean>();
  readonly changed = output<{ readonly row: VariantRow; readonly change: Partial<VariantEdit> }>();
}
