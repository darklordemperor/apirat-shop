import { ChangeDetectionStrategy, Component, model } from '@angular/core';
import { Spec } from '../../core/api/api.models';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

/** As in catalog-service. */
const MAX_SPECS = 20;

/** Facts such as the material, which customers can compare with those of other products. */
@Component({
  selector: 'app-spec-fields',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    <div class="flex items-center justify-between gap-3">
      <div>
        <h2 i18n class="font-bold">ข้อมูลจำเพาะ</h2>
        <p i18n class="text-xs text-ink-muted">
          ไม่บังคับ ใช้ชื่อเดียวกันในทุกสินค้า ลูกค้าจะเปรียบเทียบได้ทีละบรรทัด
        </p>
      </div>
      <app-shop-button
        i18n
        variant="secondary"
        [disabled]="specs().length >= max"
        (pressed)="add()"
      >
        + เพิ่มข้อมูล
      </app-shop-button>
    </div>
    @for (spec of specs(); track $index) {
      <div class="grid items-end gap-2 sm:grid-cols-[1fr_2fr_auto]">
        <label class="text-sm font-medium">
          <ng-container i18n>ชื่อข้อมูล </ng-container>
          <input
            class="field-input mt-1"
            required
            maxlength="50"
            placeholder="วัสดุ"
            i18n-placeholder
            [value]="spec.name"
            (input)="update($index, { name: $any($event.target).value })"
          />
        </label>
        <label class="text-sm font-medium">
          <ng-container i18n>รายละเอียดของข้อมูล </ng-container>
          <input
            class="field-input mt-1"
            required
            maxlength="200"
            placeholder="ผ้าฝ้าย 100%"
            i18n-placeholder
            [value]="spec.value"
            (input)="update($index, { value: $any($event.target).value })"
          />
        </label>
        <button
          type="button"
          class="py-2 text-sm font-medium text-danger hover:underline"
          ariaLabel="ลบข้อมูล {{ spec.name }}"
          i18n-ariaLabel
          (click)="remove($index)"
        >
          <ng-container i18n>ลบ</ng-container>
        </button>
      </div>
    }
  `,
})
export class SpecFieldsComponent {
  readonly specs = model.required<readonly Spec[]>();
  readonly max = MAX_SPECS;

  add(): void {
    this.specs.update((specs) => [...specs, { name: '', value: '' }]);
  }

  update(index: number, change: Partial<Spec>): void {
    this.specs.update((specs) =>
      specs.map((spec, i) => (i === index ? { ...spec, ...change } : spec)),
    );
  }

  remove(index: number): void {
    this.specs.update((specs) => specs.filter((_, i) => i !== index));
  }
}
