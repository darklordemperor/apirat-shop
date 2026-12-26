import { ChangeDetectionStrategy, Component, model } from '@angular/core';
import { toDateTimeInput } from '../../shared/format-date-time';

/** From which day on a shop sends a product that it does not have yet. */
@Component({
  selector: 'app-preorder-fields',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    <label class="flex items-center gap-2 text-sm font-medium">
      <input
        type="checkbox"
        class="accent-brand-primary"
        [checked]="shipsOn() !== null"
        (change)="shipsOn.set($any($event.target).checked ? '' : null)"
      />
      <ng-container i18n>เปิดให้สั่งจองก่อนของมา</ng-container>
    </label>
    @if (shipsOn() !== null) {
      <label class="block text-sm font-medium">
        <ng-container i18n>วันที่เริ่มส่ง </ng-container>
        <input
          class="field-input mt-1 w-48"
          type="date"
          required
          [min]="day(1)"
          [max]="day(maxDays)"
          [value]="shipsOn()"
          (input)="shipsOn.set($any($event.target).value)"
        />
      </label>
      <p i18n class="text-xs text-ink-muted">
        ใส่จำนวนที่รับจองเป็นสต็อกในหน้าสต็อก ระบบหยุดรับเมื่อครบ เวลาที่ต้องจัดส่งเริ่มนับจากวันที่เลือก
        และเมื่อถึงวันนั้นสินค้าจะขายต่อแบบปกติ
      </p>
    }
  `,
})
export class PreorderFieldsComponent {
  /** Null when the shop has the product, and empty until a day is chosen. */
  readonly shipsOn = model.required<string | null>();
  /** As in catalog-service. */
  readonly maxDays = 180;

  day(ahead: number): string {
    return toDateTimeInput(new Date(Date.now() + ahead * 86_400_000).toISOString()).slice(0, 10);
  }
}
