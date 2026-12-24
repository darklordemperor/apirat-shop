import { ChangeDetectionStrategy, Component, model } from '@angular/core';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { OptionGroupDraft } from './variant-matrix';

const MAX_OPTION_GROUPS = 3;

/** What customers can choose from, for example a color. */
@Component({
  selector: 'app-product-options',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    <div class="flex items-center justify-between gap-3">
      <div>
        <h2 i18n class="font-bold">ตัวเลือกสินค้า</h2>
        <p i18n class="text-xs text-ink-muted">เช่น สี: ดำ, ขาว — ไม่ต้องเพิ่มถ้าสินค้ามีแบบเดียว</p>
      </div>
      <app-shop-button
        i18n
        variant="secondary"
        [disabled]="groups().length >= maxGroups"
        (pressed)="addGroup()"
      >
        + เพิ่มตัวเลือก
      </app-shop-button>
    </div>
    @for (group of groups(); track $index) {
      <div class="grid items-end gap-2 sm:grid-cols-[1fr_2fr_auto]">
        <label class="text-sm font-medium">
          <ng-container i18n>ชื่อตัวเลือก </ng-container>
          <input
            class="field-input mt-1"
            required
            maxlength="50"
            placeholder="สี"
            i18n-placeholder
            [value]="group.name"
            (input)="updateGroup($index, { name: $any($event.target).value })"
          />
        </label>
        <label class="text-sm font-medium">
          <ng-container i18n>ค่า (คั่นด้วยจุลภาค) </ng-container>
          <input
            class="field-input mt-1"
            required
            placeholder="ดำ, ขาว"
            i18n-placeholder
            [value]="group.valuesText"
            (input)="updateGroup($index, { valuesText: $any($event.target).value })"
          />
        </label>
        <button
          i18n
          type="button"
          class="py-2 text-sm font-medium text-danger hover:underline"
          (click)="removeGroup($index)"
        >
          ลบ
        </button>
      </div>
    }
  `,
})
export class ProductOptionsComponent {
  readonly groups = model.required<readonly OptionGroupDraft[]>();
  readonly maxGroups = MAX_OPTION_GROUPS;

  addGroup(): void {
    this.groups.update((groups) => [...groups, { name: '', valuesText: '' }]);
  }

  updateGroup(index: number, change: Partial<OptionGroupDraft>): void {
    this.groups.update((groups) =>
      groups.map((group, i) => (i === index ? { ...group, ...change } : group)),
    );
  }

  removeGroup(index: number): void {
    this.groups.update((groups) => groups.filter((_, i) => i !== index));
  }
}
