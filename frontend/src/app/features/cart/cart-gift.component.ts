import { ChangeDetectionStrategy, Component, model } from '@angular/core';
import { Gift } from '../../core/api/api.models';

/** Whether the goods are a present, and what the shop puts into the parcel then. */
@Component({
  selector: 'app-cart-gift',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3', 'data-testid': 'gift' },
  template: `
    <label class="flex items-start gap-2 font-medium">
      <input
        type="checkbox"
        class="mt-0.5 size-4 shrink-0 accent-brand-primary"
        [checked]="gift() !== null"
        (change)="gift.set($any($event.target).checked ? { message: '', hidePrices: true } : null)"
      />
      <span i18n>ส่งเป็นของขวัญ</span>
    </label>
    @if (gift(); as present) {
      <label class="block font-medium">
        <ng-container i18n>ข้อความถึงผู้รับ </ng-container>
        <textarea
          class="field-input mt-1"
          rows="3"
          maxlength="300"
          placeholder="เช่น สุขสันต์วันเกิดนะ"
          i18n-placeholder
          [value]="present.message"
          (input)="gift.set({ message: $any($event.target).value, hidePrices: present.hidePrices })"
        ></textarea>
      </label>
      <label class="flex items-start gap-2">
        <input
          type="checkbox"
          class="mt-0.5 size-4 shrink-0 accent-brand-primary"
          [checked]="present.hidePrices"
          (change)="gift.set({ message: present.message, hidePrices: $any($event.target).checked })"
        />
        <span i18n>ไม่แสดงราคาในใบแนบพัสดุ</span>
      </label>
      <p i18n class="text-xs text-ink-muted">
        ใส่ที่อยู่ของผู้รับด้านบน ร้านจะพิมพ์ข้อความนี้ลงในใบแนบพัสดุ ใบเสร็จมีเฉพาะคุณที่เห็น
      </p>
    }
  `,
})
export class CartGiftComponent {
  /** Null unless it is one. */
  readonly gift = model.required<Gift | null>();
}
