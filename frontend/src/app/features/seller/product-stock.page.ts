import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { SellerProduct, StockItem } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { formatDate } from '../../shared/format-date-time';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { LowStockSettingComponent } from './low-stock-setting.component';
import { StockHistoryComponent } from './stock-history.component';

@Component({
  selector: 'app-product-stock-page',
  imports: [
    LowStockSettingComponent,
    OnlyCharactersDirective,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
    StockHistoryComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a i18n routerLink="/seller" class="text-sm font-medium text-brand-primary hover:underline">
      ← กลับ Seller Center
    </a>
    @if (loadError(); as failure) {
      <p class="panel mt-4 text-sm text-danger" role="alert">{{ message(failure) }}</p>
    } @else if (product.hasValue() && stock.hasValue()) {
      <h1 i18n class="mt-2 text-xl font-bold text-ink-primary">สต็อก: {{ product.value().name }}</h1>
      @if (product.value().preorderShipsOn; as day) {
        <p i18n class="mt-1 text-sm text-ink-muted" data-testid="preorder">
          สินค้านี้เปิดให้สั่งจอง ร้านเริ่มส่ง {{ date(day) }} ตัวเลขด้านล่างคือจำนวนที่ยังรับจอง
        </p>
      }
      @if (notice()) {
        <p class="mt-2 text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (error()) {
        <p class="mt-2 text-sm text-danger" role="alert">{{ error() }}</p>
      }
      <ul class="mt-4 space-y-2">
        @for (row of rows(); track row.variant.id) {
          <li class="panel flex flex-wrap items-center justify-between gap-3 text-sm">
            <div>
              <p class="font-semibold">{{ row.label }}</p>
              <p class="text-xs text-ink-muted">
                SKU {{ row.variant.sku }}
                @if (row.stock; as item) {
                  <ng-container i18n
                    >· จองอยู่ {{ item.reserved }} · พร้อมขาย {{ item.available }}</ng-container
                  >
                }
              </p>
            </div>
            @if (row.stock; as item) {
              <form
                class="flex items-center gap-2"
                (submit)="$event.preventDefault(); save(item, onHand.valueAsNumber)"
              >
                <input
                  #onHand
                  appOnly="digits"
                  type="number"
                  class="field-input w-28"
                  required
                  step="1"
                  max="1000000"
                  [min]="item.reserved"
                  ariaLabel="จำนวนคงคลัง {{ row.label }}"
                  i18n-ariaLabel
                  [value]="item.onHand"
                />
                <app-shop-button i18n type="submit" variant="secondary" [disabled]="busy()">
                  บันทึก
                </app-shop-button>
              </form>
            } @else {
              <app-shop-button i18n variant="secondary" (pressed)="stock.reload()">
                กำลังเปิดสต็อก กดเพื่อโหลดใหม่
              </app-shop-button>
            }
          </li>
        }
      </ul>
      <app-low-stock-setting class="mt-4" [productId]="productId" />
      <app-stock-history class="mt-4" [productId]="productId" [labels]="labels()" />
    } @else {
      <app-skeleton class="mt-4" shape="rows" [count]="3" />
    }
  `,
})
export class ProductStockPageComponent {
  private readonly api = inject(SellerApi);
  readonly productId = inject(ActivatedRoute).snapshot.paramMap.get('id')!;

  readonly product = httpResource<SellerProduct>(() => `/api/v1/seller/products/${this.productId}`);
  readonly stock = httpResource<readonly StockItem[]>(() => ({
    url: '/api/v1/seller/inventory',
    params: { productId: this.productId },
  }));
  readonly loadError = computed(() => this.product.error() ?? this.stock.error());
  readonly rows = computed(() => {
    if (!this.product.hasValue() || !this.stock.hasValue()) {
      return [];
    }
    const byVariant = new Map(this.stock.value().map((item) => [item.variantId, item]));
    return this.product.value().variants.map((variant) => ({
      variant,
      label: variant.optionValues.join(' / ') || $localize`แบบมาตรฐาน`,
      stock: byVariant.get(variant.id),
    }));
  });
  readonly labels = computed(() => new Map(this.rows().map((row) => [row.variant.id, row.label])));
  private readonly history = viewChild(StockHistoryComponent);
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;
  readonly date = formatDate;

  async save(item: StockItem, onHand: number): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await this.api.setStock(item.variantId, onHand, item.onHand);
      this.notice.set($localize`บันทึกสต็อกแล้ว`);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.stock.reload();
      this.history()?.reload();
    }
  }
}
