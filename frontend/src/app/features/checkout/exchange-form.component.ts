import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { Order, ProductDetail, VariantAvailability } from '../../core/api/api.models';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

export interface ExchangeChoice {
  readonly variantId: string;
  readonly replacementVariantId: string;
  readonly reason: string;
}

/** Asks which variant the customer wants instead of the one they got. */
@Component({
  selector: 'app-exchange-form',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <form
      class="mt-3 space-y-3 border-t border-border-subtle pt-3"
      (submit)="$event.preventDefault(); submit()"
    >
      @if (items().length > 1) {
        <label class="block text-xs font-medium">
          <ng-container i18n>สินค้าที่ต้องการเปลี่ยน </ng-container>
          <select class="field-select mt-1" (change)="variantId.set($any($event.target).value)">
            @for (item of items(); track item.variantId) {
              <option [value]="item.variantId" [selected]="item.variantId === variantId()">
                {{ item.productName }} {{ item.optionLabel }} × {{ item.quantity }}
              </option>
            }
          </select>
        </label>
      }
      @if (product.error() ?? stock.error()) {
        <p i18n class="text-danger" role="alert">
          โหลดแบบอื่นของสินค้านี้ไม่ได้ สินค้าอาจเลิกขายแล้ว ยังขอคืนสินค้าได้
        </p>
      } @else if (!stock.hasValue() && !none()) {
        <app-skeleton shape="lines" [count]="2" />
      } @else if (none()) {
        <p i18n>ไม่มีแบบอื่นที่ราคาเท่ากันและมีของพอ ขอคืนสินค้าแทนได้</p>
      } @else {
        <label class="block text-xs font-medium">
          <ng-container i18n>เปลี่ยนเป็น </ng-container>
          <select
            class="field-select mt-1"
            required
            (change)="replacementId.set($any($event.target).value)"
          >
            <option i18n value="" hidden [selected]="replacementId() === ''">เลือกแบบใหม่</option>
            @for (option of options(); track option.id) {
              <option [value]="option.id" [selected]="option.id === replacementId()">
                {{ option.label }}
              </option>
            }
          </select>
        </label>
        <label class="block text-xs font-medium">
          <ng-container i18n>เหตุผลที่ขอเปลี่ยน </ng-container>
          <textarea
            class="field-input mt-1"
            rows="2"
            required
            maxlength="500"
            placeholder="เช่น ใส่แล้วคับไป"
            i18n-placeholder
            (input)="reason.set($any($event.target).value)"
          ></textarea>
        </label>
        <p i18n class="text-xs text-ink-muted">
          เปลี่ยนครบทั้ง {{ item().quantity }} ชิ้นเป็นแบบใหม่ที่ราคาเท่ากัน คำสั่งซื้อหนึ่งเปลี่ยนได้ครั้งเดียว
          เมื่อร้านรับเปลี่ยนแล้วจึงส่งของคืน
        </p>
      }
      <div class="flex flex-wrap gap-2">
        @if (stock.hasValue() && !none()) {
          <app-shop-button i18n type="submit" [disabled]="busy()">ส่งคำขอเปลี่ยน</app-shop-button>
        }
        <app-shop-button i18n variant="secondary" (pressed)="dismissed.emit()"
          >ไม่เปลี่ยน</app-shop-button
        >
      </div>
    </form>
  `,
})
export class ExchangeFormComponent {
  readonly order = input.required<Order>();
  readonly busy = input(false);
  readonly confirmed = output<ExchangeChoice>();
  readonly dismissed = output();

  /** Without options there is nothing to change to. */
  readonly items = computed(() => this.order().items.filter((item) => item.optionLabel));
  /** Stays when the list of orders is loaded again. */
  readonly variantId = linkedSignal<string, string>({
    source: () => this.items()[0].variantId,
    computation: (first, previous) => previous?.value ?? first,
  });
  readonly item = computed(
    () => this.items().find((item) => item.variantId === this.variantId()) ?? this.items()[0],
  );
  private readonly slug = computed(() => this.item().productSlug);
  readonly product = httpResource<ProductDetail>(
    () => `/api/v1/products/${encodeURIComponent(this.slug())}`,
  );
  /** Of the same price as what was bought, as it is now. */
  private readonly others = computed(() => {
    if (!this.product.hasValue() || this.product.value().preorderShipsOn) {
      return [];
    }
    const { variants } = this.product.value();
    const bought = variants.find((variant) => variant.id === this.variantId());
    const price = bought?.price ?? this.item().unitPrice;
    return variants.filter((variant) => variant !== bought && variant.price === price);
  });
  readonly stock = httpResource<readonly VariantAvailability[]>(() => {
    const variantIds = this.others().map((variant) => variant.id);
    return variantIds.length > 0
      ? { url: '/api/v1/inventory/availability', params: { variantIds } }
      : undefined;
  });
  readonly options = computed(() => {
    const enough = new Set(
      (this.stock.hasValue() ? this.stock.value() : [])
        .filter((item) => item.available >= this.item().quantity)
        .map((item) => item.variantId),
    );
    return this.others()
      .filter((variant) => enough.has(variant.id))
      .map(({ id, optionValues }) => ({ id, label: optionValues.join(' / ') }));
  });
  readonly none = computed(
    () =>
      this.product.hasValue() &&
      (this.others().length === 0 || (this.stock.hasValue() && this.options().length === 0)),
  );
  readonly replacementId = linkedSignal<string, string>({
    source: this.variantId,
    computation: () => '',
  });
  readonly reason = signal('');

  protected submit(): void {
    const reason = this.reason().trim();
    const replacementVariantId = this.replacementId();
    if (reason && replacementVariantId) {
      this.confirmed.emit({ variantId: this.item().variantId, replacementVariantId, reason });
    }
  }
}
