import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { OrderItem, Units } from '../../core/api/api.models';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';

/** Asks how many units of each item of an order something is about. */
@Component({
  selector: 'app-unit-picker',
  imports: [OnlyCharactersDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block w-full' },
  template: `
    <fieldset>
      <legend class="text-xs font-medium">{{ label() }}</legend>
      <ul class="mt-1 space-y-1">
        @for (item of items(); track item.variantId) {
          <li>
            <label class="flex items-center gap-2 text-sm">
              <input
                type="number"
                appOnly="digits"
                class="field-input w-20"
                min="0"
                required
                [max]="item.quantity"
                [value]="quantityOf(item)"
                (input)="set(item, $any($event.target).valueAsNumber)"
              />
              <span i18n class="min-w-0">
                จาก {{ item.quantity }} ชิ้น · {{ item.productName }} {{ item.optionLabel }}
              </span>
            </label>
          </li>
        }
      </ul>
    </fieldset>
  `,
})
export class UnitPickerComponent {
  readonly label = input.required<string>();
  /** `quantity` is the most that can be chosen. */
  readonly items = input.required<readonly OrderItem[]>();
  /** Without those of which nothing is chosen. */
  readonly units = model.required<readonly Units[]>();

  protected quantityOf(item: OrderItem): number {
    return this.units().find((unit) => unit.variantId === item.variantId)?.quantity ?? 0;
  }

  protected set(item: OrderItem, quantity: number): void {
    const others = this.units().filter((unit) => unit.variantId !== item.variantId);
    this.units.set(quantity > 0 ? [...others, { variantId: item.variantId, quantity }] : others);
  }
}

/** Every unit of these items. */
export function allUnits(items: readonly OrderItem[]): readonly Units[] {
  return items.map(({ variantId, quantity }) => ({ variantId, quantity }));
}
