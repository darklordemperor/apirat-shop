import { ChangeDetectionStrategy, Component, model } from '@angular/core';
import { SellerProduct } from '../../core/api/api.models';
import { toDateTimeInput } from '../../shared/format-date-time';

/** When customers can see a product: now, from a certain time on, or not yet. */
export interface Publishing {
  readonly from: 'NOW' | 'TIME' | 'OPEN';
  /** For `TIME`, as the field has it. */
  readonly at: string;
}

export function publishingOf({
  hidden,
  publishAt,
}: Pick<SellerProduct, 'hidden' | 'publishAt'>): Publishing {
  return publishAt
    ? { from: 'TIME', at: toDateTimeInput(publishAt) }
    : { from: hidden ? 'OPEN' : 'NOW', at: '' };
}

@Component({
  selector: 'app-publish-fields',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3 text-sm' },
  template: `
    <fieldset class="space-y-2">
      <legend i18n class="mb-2 font-bold">การเปิดขาย</legend>
      @for (option of options; track option.from) {
        <label class="flex items-start gap-2">
          <input
            type="radio"
            name="publishing"
            class="mt-1 accent-brand-primary"
            [value]="option.from"
            [checked]="option.from === publishing().from"
            (change)="publishing.set({ from: option.from, at: publishing().at })"
          />
          <span>
            <span class="font-medium">{{ option.label }}</span>
            <span class="block text-xs text-ink-muted">{{ option.hint }}</span>
          </span>
        </label>
      }
    </fieldset>
    @if (publishing().from === 'TIME') {
      <label class="block font-medium">
        <ng-container i18n>เริ่มขายเมื่อ </ng-container>
        <input
          class="field-input mt-1 w-60"
          type="datetime-local"
          required
          [min]="time(0)"
          [max]="time(maxDays)"
          [value]="publishing().at"
          (input)="publishing.set({ from: 'TIME', at: $any($event.target).value })"
        />
      </label>
    }
  `,
})
export class PublishFieldsComponent {
  readonly publishing = model.required<Publishing>();
  /** As in catalog-service. */
  readonly maxDays = 180;
  readonly options: readonly {
    readonly from: Publishing['from'];
    readonly label: string;
    readonly hint: string;
  }[] = [
    { from: 'NOW', label: $localize`ขายทันที`, hint: $localize`ลูกค้าเห็นและซื้อได้เมื่อบันทึก` },
    { from: 'TIME', label: $localize`ตั้งเวลาขาย`, hint: $localize`ระบบเปิดขายให้เองตามเวลา` },
    {
      from: 'OPEN',
      label: $localize`ยังไม่ขาย`,
      hint: $localize`เก็บเป็นร่างไว้ก่อน ยังไม่ต้องกรอกครบ กลับมาแก้และเปิดขายภายหลังได้`,
    },
  ];

  time(daysAhead: number): string {
    return toDateTimeInput(new Date(Date.now() + daysAhead * 86_400_000).toISOString());
  }
}
