import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CartItem } from '../../core/api/api.models';
import { formatDate } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { RegularPriceComponent } from '../../shared/ui/regular-price.component';
import { isBuyable } from './cart-selection';

/** One line of the cart. It lays out inside the list item around it. */
@Component({
  selector: 'app-cart-item',
  imports: [OnlyCharactersDirective, ProductImageComponent, RegularPriceComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'contents' },
  template: `
    @let item = this.item();
    <input
      type="checkbox"
      class="mt-1 accent-brand-primary"
      ariaLabel="เลือก {{ item.productName }}"
      i18n-ariaLabel
      [checked]="selected()"
      [disabled]="closed() || !buyable(item)"
      (change)="toggled.emit()"
    />
    <app-product-image
      class="w-16 shrink-0 text-2xl"
      [name]="item.productName"
      [url]="item.imageUrl"
      [lazy]="true"
    />
    <div class="min-w-0 flex-1">
      <a [routerLink]="['/products', item.productSlug]" class="font-semibold hover:underline">
        {{ item.productName }}
      </a>
      @if (item.optionLabel) {
        <p class="text-xs text-ink-muted">{{ item.optionLabel }}</p>
      }
      <p class="text-xs text-ink-muted">
        <ng-container i18n>{{ price(item.unitPrice) }} / ชิ้น </ng-container>
        @if (item.regularPrice; as regular) {
          <app-regular-price [amount]="regular" />
        }
      </p>
      @if (item.preorderShipsOn; as day) {
        <p i18n class="text-xs font-medium text-brand-primary">สั่งจอง · ร้านเริ่มส่ง {{ date(day) }}</p>
      }
      @if (!item.sellable) {
        <p i18n class="text-xs font-semibold text-danger">สินค้านี้หยุดขายแล้ว</p>
      } @else if (item.available === 0) {
        <p i18n class="text-xs font-semibold text-danger">สินค้าหมด</p>
      } @else if (item.available !== null && item.available < item.quantity) {
        <p i18n class="text-xs font-semibold text-danger">
          เหลือ {{ item.available }} ชิ้น กรุณาลดจำนวน
        </p>
      }
      <div class="mt-2 flex flex-wrap items-center gap-3">
        <input
          appOnly="digits"
          type="number"
          class="field-input w-20"
          min="1"
          max="99"
          ariaLabel="จำนวน {{ item.productName }}"
          i18n-ariaLabel
          [value]="item.quantity"
          [disabled]="busy()"
          (change)="chooseQuantity($any($event.target))"
        />
        <button
          i18n
          type="button"
          class="font-medium text-brand-primary hover:underline"
          [disabled]="busy()"
          (click)="savedForLater.emit()"
        >
          เก็บไว้ซื้อทีหลัง
        </button>
        <button
          i18n
          type="button"
          class="font-medium text-danger hover:underline"
          [disabled]="busy()"
          (click)="removed.emit()"
        >
          ลบ
        </button>
      </div>
    </div>
    <p class="font-semibold text-brand-primary">{{ price(item.lineTotal) }}</p>
  `,
})
export class CartItemComponent {
  readonly item = input.required<CartItem>();
  readonly selected = input.required<boolean>();
  readonly busy = input.required<boolean>();
  /** The shop takes no orders today. */
  readonly closed = input.required<boolean>();
  readonly toggled = output<void>();
  readonly quantityChosen = output<number>();
  readonly removed = output<void>();
  readonly savedForLater = output<void>();

  readonly price = formatPrice;
  readonly date = formatDate;
  readonly buyable = isBuyable;

  chooseQuantity(input: HTMLInputElement): void {
    const quantity = input.valueAsNumber;
    if (Number.isInteger(quantity) && quantity >= 1 && quantity <= 99) {
      this.quantityChosen.emit(quantity);
    } else {
      input.value = String(this.item().quantity);
    }
  }
}
