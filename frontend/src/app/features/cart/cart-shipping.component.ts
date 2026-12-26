import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { Carrier, ShopPreview } from '../../core/api/api.models';
import { formatDate } from '../../shared/format-date-time';
import { formatPrice, formatWeight } from '../../shared/format-price';
import { deliveryName } from '../checkout/order-status';

/** How the selected products of one shop are sent, and what that costs. */
@Component({
  selector: 'app-cart-shipping',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'mt-1 block text-xs text-ink-muted', 'data-testid': 'cart-shipping' },
  template: `
    @if (quote().carriers.length > 1) {
      <label class="flex flex-wrap items-center gap-2">
        <ng-container i18n>จัดส่งโดย </ng-container>
        <select
          class="field-select w-auto py-1"
          (change)="carrierChosen.emit($any($event.target).value)"
        >
          @for (option of quote().carriers; track option.carrier) {
            <option [value]="option.carrier" [selected]="option.carrier === quote().carrier">
              {{ name(option.carrier) }} · {{ fee(option.fee) }}
            </option>
          }
        </select>
      </label>
    } @else {
      {{ name(quote().carrier) }} · {{ fee(quote().shippingFee) }}
    }
    <ng-container i18n>น้ำหนักรวม {{ weight(quote().weightGrams) }} </ng-container>
    @if (quote().shipsOn; as day) {
      <p class="font-medium text-ink-primary" data-testid="ships-on">
        @if (quote().parcels?.apart) {
          <ng-container i18n>สินค้าที่มีอยู่ส่งก่อน สินค้าสั่งจองเริ่มส่ง {{ date(day) }}</ng-container>
        } @else {
          <ng-container i18n>ร้านส่งทุกชิ้นที่เลือกพร้อมกัน ตั้งแต่ {{ date(day) }}</ng-container>
        }
      </p>
      @if (quote().parcels; as parcels) {
        <label class="mt-1 flex items-start gap-2" data-testid="send-apart">
          <input
            type="checkbox"
            class="mt-0.5"
            [checked]="parcels.apart"
            (change)="apartChosen.emit($any($event.target).checked)"
          />
          <span i18n
            >แยกส่งสินค้าที่มีอยู่ก่อน เป็น 2 พัสดุ ค่าส่งรวม {{ fee(parcels.feeApart) }} (ส่งพร้อมกัน
            {{ fee(parcels.feeTogether) }})</span
          >
        </label>
      }
    }
    @if (missing(); as amount) {
      <span i18n class="font-medium text-brand-primary">· ซื้อเพิ่มอีก {{ price(amount) }} ส่งฟรี</span>
    }
  `,
})
export class CartShippingComponent {
  readonly quote = input.required<ShopPreview>();
  /** See {@link missingForFree}. */
  readonly missing = input<number | null>(null);
  readonly carrierChosen = output<Carrier>();
  readonly apartChosen = output<boolean>();

  readonly name = deliveryName;
  readonly price = formatPrice;
  readonly date = formatDate;
  readonly weight = formatWeight;

  fee(amount: number): string {
    return amount === 0 ? $localize`ส่งฟรี` : formatPrice(amount);
  }
}
