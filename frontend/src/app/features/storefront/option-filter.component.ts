import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  linkedSignal,
  output,
} from '@angular/core';
import { OptionGroup } from '../../core/api/api.models';

export type SearchParams = Readonly<Record<string, string | number | readonly string[]>>;

/** The sizes, colors and so on of the products that a search finds. A choice is written like "Size:M". */
@Component({
  selector: 'app-option-filter',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block text-sm' },
  template: `
    <details [open]="chosen().length > 0">
      <summary class="w-fit cursor-pointer font-medium text-ink-primary">
        <ng-container i18n>สี ไซซ์ และตัวเลือกอื่น</ng-container>
        @if (chosen().length) {
          <span class="ml-1 text-brand-primary">({{ chosen().length }})</span>
        }
      </summary>
      <div class="panel mt-2 space-y-3">
        @for (group of groups(); track group.name) {
          <fieldset>
            <legend class="text-xs font-semibold text-ink-muted">{{ group.name }}</legend>
            <div class="mt-1.5 flex flex-wrap gap-2">
              @for (value of group.values; track value) {
                @let choice = group.name + ':' + value;
                <button
                  type="button"
                  class="rounded-lg border px-3 py-1.5 font-medium"
                  [class]="
                    chosen().includes(choice)
                      ? 'border-brand-primary text-brand-primary'
                      : 'border-border-subtle text-ink-muted hover:text-ink-primary'
                  "
                  [attr.aria-pressed]="chosen().includes(choice)"
                  (click)="toggle(choice)"
                >
                  {{ value }}
                </button>
              }
            </div>
          </fieldset>
        } @empty {
          @if (!options.isLoading()) {
            <p i18n class="text-ink-muted">สินค้าเหล่านี้ไม่มีตัวเลือกให้กรอง</p>
          }
        }
      </div>
    </details>
  `,
})
export class OptionFilterComponent {
  /** What else the customer searches for. */
  readonly search = input.required<SearchParams>();
  readonly chosen = input.required<readonly string[]>();
  readonly chosenChange = output<readonly string[]>();

  readonly options = httpResource<readonly OptionGroup[]>(() => ({
    url: '/api/v1/products/options',
    params: this.search(),
  }));
  /** The choices from before stay until the new ones are known. */
  private readonly offered = linkedSignal<
    readonly OptionGroup[] | undefined,
    readonly OptionGroup[]
  >({
    source: () => (this.options.hasValue() ? this.options.value() : undefined),
    computation: (groups, previous) => groups ?? previous?.value ?? [],
  });
  /** With what is chosen but no longer offered: otherwise nobody could take it back. */
  readonly groups = computed(() => {
    const groups = this.offered().map(({ name, values }) => ({ name, values: [...values] }));
    for (const choice of this.chosen()) {
      const colon = choice.indexOf(':');
      const [name, value] = [choice.slice(0, colon), choice.slice(colon + 1)];
      const group = groups.find((known) => known.name === name);
      if (!group) {
        groups.push({ name, values: [value] });
      } else if (!group.values.includes(value)) {
        group.values.push(value);
      }
    }
    return groups;
  });

  toggle(choice: string): void {
    const chosen = this.chosen();
    this.chosenChange.emit(
      chosen.includes(choice) ? chosen.filter((other) => other !== choice) : [...chosen, choice],
    );
  }
}
