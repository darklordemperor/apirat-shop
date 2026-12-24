import { ChangeDetectionStrategy, Component, model } from '@angular/core';
import { ProductRequest, SellerProduct } from '../../core/api/api.models';
import { toDateTimeInput } from '../../shared/format-date-time';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';

/** A sale as its fields have it. */
export interface SaleDraft {
  readonly active: boolean;
  readonly startsAt: string;
  readonly endsAt: string;
  /** Empty for no limit, as is the next one. */
  readonly quantity: string;
  readonly perCustomer: string;
  readonly claimed: number;
}

export function saleDraft(sale: SellerProduct['sale']): SaleDraft {
  return {
    active: sale !== null,
    startsAt: sale ? toDateTimeInput(sale.startsAt) : '',
    endsAt: sale ? toDateTimeInput(sale.endsAt) : '',
    quantity: String(sale?.quantity ?? ''),
    perCustomer: String(sale?.perCustomer ?? ''),
    claimed: sale?.claimed ?? 0,
  };
}

export function saleRequest(draft: SaleDraft): ProductRequest['sale'] {
  return draft.active
    ? {
        startsAt: new Date(draft.startsAt).toISOString(),
        endsAt: new Date(draft.endsAt).toISOString(),
        quantity: Number(draft.quantity) || null,
        perCustomer: Number(draft.perCustomer) || null,
      }
    : null;
}

/** When a product is on sale, and for how many units. */
@Component({
  selector: 'app-sale-fields',
  imports: [OnlyCharactersDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    <label class="flex items-center gap-2 text-sm font-medium">
      <input
        type="checkbox"
        class="accent-brand-primary"
        [checked]="sale().active"
        (change)="change({ active: $any($event.target).checked })"
      />
      <ng-container i18n>ลดราคาตามช่วงเวลา</ng-container>
    </label>
    @if (sale().active) {
      <div class="grid gap-2 sm:grid-cols-2">
        <label class="text-sm font-medium">
          <ng-container i18n>เริ่มลดราคา </ng-container>
          <input
            class="field-input mt-1"
            type="datetime-local"
            required
            [value]="sale().startsAt"
            (input)="change({ startsAt: $any($event.target).value })"
          />
        </label>
        <label class="text-sm font-medium">
          <ng-container i18n>สิ้นสุด </ng-container>
          <input
            class="field-input mt-1"
            type="datetime-local"
            required
            [min]="sale().startsAt"
            [value]="sale().endsAt"
            (input)="change({ endsAt: $any($event.target).value })"
          />
        </label>
        <label class="text-sm font-medium">
          <ng-container i18n>ขายราคานี้ทั้งหมดกี่ชิ้น </ng-container>
          <input
            appOnly="digits"
            class="field-input mt-1"
            type="number"
            min="1"
            max="1000000"
            placeholder="ไม่จำกัด"
            i18n-placeholder
            [value]="sale().quantity"
            (input)="change({ quantity: $any($event.target).value })"
          />
        </label>
        <label class="text-sm font-medium">
          <ng-container i18n>ซื้อได้คนละไม่เกินกี่ชิ้น </ng-container>
          <input
            appOnly="digits"
            class="field-input mt-1"
            type="number"
            min="1"
            max="99"
            placeholder="ไม่จำกัด"
            i18n-placeholder
            [value]="sale().perCustomer"
            (input)="change({ perCustomer: $any($event.target).value })"
          />
        </label>
      </div>
      <p class="text-xs text-ink-muted">
        <ng-container i18n
          >ถ้าจำกัดจำนวน สินค้าจะขึ้นแถว Flash Sale ในหน้าแรก และกลับเป็นราคาปกติทันทีที่ขายครบ
        </ng-container>
        @if (sale().claimed > 0) {
          <ng-container i18n>ตอนนี้มีคนสั่งแล้ว {{ sale().claimed }} ชิ้น</ng-container>
        }
      </p>
      <p i18n class="text-xs text-ink-muted">
        ใส่ราคาลดเฉพาะแบบที่ต้องการลด หน้าร้านจะกลับเป็นราคาปกติเองเมื่อสิ้นสุด
      </p>
    }
  `,
})
export class SaleFieldsComponent {
  readonly sale = model.required<SaleDraft>();

  change(change: Partial<SaleDraft>): void {
    this.sale.update((sale) => ({ ...sale, ...change }));
  }
}
