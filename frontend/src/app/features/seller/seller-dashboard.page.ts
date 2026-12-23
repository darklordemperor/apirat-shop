import { HttpErrorResponse, httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ManagedProduct, Page, ProductStockTotal, Shop } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPriceRange } from '../../shared/format-price';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { TwoStepHintComponent } from '../account/two-step-hint.component';
import { LowStockComponent } from './low-stock.component';
import { MallApplicationComponent } from './mall-application.component';
import { SalesSummaryComponent } from './sales-summary.component';

@Component({
  selector: 'app-seller-dashboard-page',
  imports: [
    LowStockComponent,
    MallApplicationComponent,
    OnlyCharactersDirective,
    ProductImageComponent,
    RouterLink,
    SalesSummaryComponent,
    ShopButtonComponent,
    TwoStepHintComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-5">
      <div class="flex items-center justify-between">
        <h1 class="text-xl font-bold text-ink-primary">Seller Center</h1>
        <a
          routerLink="/seller/orders"
          class="text-sm font-semibold text-brand-primary hover:underline"
        >
          คำสั่งซื้อของร้าน →
        </a>
      </div>

      <app-two-step-hint />

      @if (hasNoShop()) {
        <div class="panel text-sm">
          <p>บัญชีนี้ยังไม่มีร้านค้า หรือร้านที่เพิ่งอนุมัติกำลังถูกสร้าง</p>
          <a
            routerLink="/sell"
            class="mt-2 inline-block font-semibold text-brand-primary hover:underline"
          >
            ดูสถานะ / สมัครเปิดร้าน →
          </a>
        </div>
      } @else if (shop.hasValue()) {
        <div class="panel flex flex-wrap items-end justify-between gap-4">
          <div>
            <h2 class="font-bold">{{ shop.value().name }}</h2>
            <p class="text-sm text-ink-muted">{{ shop.value().description }}</p>
          </div>
          <form
            class="flex flex-wrap items-end gap-2"
            (submit)="$event.preventDefault(); saveShipping(fee.valueAsNumber, free.valueAsNumber)"
          >
            <label class="text-sm font-medium">
              ค่าจัดส่งต่อคำสั่งซื้อ (บาท)
              <input
                #fee
                appOnly="decimal"
                class="field-input mt-1"
                type="number"
                min="0"
                max="999999.99"
                step="0.01"
                required
                [value]="shop.value().shippingFee"
              />
            </label>
            <label class="text-sm font-medium">
              ส่งฟรีเมื่อซื้อครบ (บาท)
              <input
                #free
                appOnly="decimal"
                class="field-input mt-1"
                type="number"
                min="0.01"
                max="999999999.99"
                step="0.01"
                placeholder="ไม่มี"
                [value]="shop.value().freeShippingFrom ?? ''"
              />
            </label>
            <app-shop-button type="submit" variant="secondary">บันทึก</app-shop-button>
          </form>
        </div>
        <app-sales-summary />
        <app-low-stock />
        <app-mall-application />
      }

      @if (notice()) {
        <p class="text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }

      <div class="flex flex-wrap items-center justify-between gap-2">
        <h2 class="font-bold">สินค้าของฉัน</h2>
        @if (shop.hasValue()) {
          <div class="flex items-center gap-4">
            <a
              routerLink="/seller/products/csv"
              class="text-sm font-semibold text-brand-primary hover:underline"
            >
              หลายรายการด้วยไฟล์
            </a>
            <a
              routerLink="/seller/products/new"
              class="rounded-xl bg-brand-primary px-4 py-2 text-sm font-semibold text-white"
            >
              + เพิ่มสินค้า
            </a>
          </div>
        }
      </div>

      <form role="search" class="flex gap-2" (submit)="$event.preventDefault(); search(text.value)">
        <input
          #text
          type="search"
          name="q"
          class="field-input min-w-0 flex-1"
          aria-label="ค้นหาสินค้าของร้าน"
          placeholder="ค้นหาชื่อสินค้า"
        />
        <app-shop-button type="submit" variant="secondary">ค้นหา</app-shop-button>
      </form>

      @if (products.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(products.error()) }}</p>
      } @else if (products.hasValue()) {
        <ul class="space-y-2">
          @for (item of products.value().items; track item.id) {
            <li class="panel flex flex-wrap items-center gap-3">
              <app-product-image
                class="w-14 shrink-0 text-xl"
                [name]="item.name"
                [url]="item.imageUrl"
                [lazy]="true"
              />
              <div class="min-w-0 flex-1 basis-48">
                <p class="truncate font-semibold">{{ item.name }}</p>
                <p class="text-xs text-ink-muted">
                  {{ priceRange(item) }} · {{ item.variantCount }} ตัวเลือก
                  @if (stockOf(item); as stock) {
                    ·
                    <span [class]="stock.empty ? 'font-semibold text-danger' : ''">{{
                      stock.text
                    }}</span>
                  }
                  @if (item.onSale) {
                    · กำลังลดราคา
                  }
                  @if (item.hidden) {
                    <span class="font-semibold text-ink-primary">· ซ่อนอยู่</span>
                  }
                  @if (item.blocked) {
                    <span class="font-semibold text-danger">· ถูกผู้ดูแลระบบระงับ</span>
                  }
                </p>
              </div>
              <div class="flex flex-wrap items-center gap-4 text-sm font-medium">
                <a
                  [routerLink]="['/seller/products', item.id, 'stock']"
                  class="text-brand-primary hover:underline"
                >
                  สต็อก
                </a>
                <a
                  [routerLink]="['/seller/products', item.id]"
                  class="text-brand-primary hover:underline"
                >
                  แก้ไข
                </a>
                <button
                  type="button"
                  class="text-brand-primary hover:underline"
                  [attr.aria-label]="(item.hidden ? 'แสดง ' : 'ซ่อน ') + item.name"
                  (click)="setHidden(item, !item.hidden)"
                >
                  {{ item.hidden ? 'แสดง' : 'ซ่อน' }}
                </button>
                <button
                  type="button"
                  class="border-l border-border-subtle pl-4 text-danger hover:underline"
                  (click)="remove(item)"
                >
                  ลบ
                </button>
              </div>
            </li>
          } @empty {
            <li class="panel text-center text-sm text-ink-muted">
              {{ query() ? 'ไม่พบสินค้าที่ค้นหา' : 'ยังไม่มีสินค้า' }}
            </li>
          }
        </ul>
        @if (products.value().totalPages > 1) {
          <div class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ products.value().totalPages }}</span>
            <app-shop-button
              variant="secondary"
              [disabled]="page() + 1 >= products.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
      } @else {
        <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
      }
    </section>
  `,
})
export class SellerDashboardPageComponent {
  private readonly api = inject(ShopApi);

  readonly page = signal(0);
  readonly query = signal('');
  readonly shop = httpResource<Shop>(() => '/api/v1/seller/shop');
  readonly products = httpResource<Page<ManagedProduct>>(() => ({
    url: '/api/v1/seller/products',
    params: { q: this.query(), page: this.page() },
  }));
  private readonly totals = httpResource<readonly ProductStockTotal[]>(() => {
    const productIds = this.products.hasValue()
      ? this.products.value().items.map((item) => item.id)
      : [];
    return productIds.length > 0
      ? { url: '/api/v1/seller/inventory/totals', params: { productIds } }
      : undefined;
  });
  readonly hasNoShop = computed(() => {
    const error = this.shop.error();
    return error instanceof HttpErrorResponse && error.status === 404;
  });
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;

  priceRange(item: ManagedProduct): string {
    return formatPriceRange(item.minPrice, item.maxPrice);
  }

  /** Undefined until the stock is known; the list works without it. */
  stockOf(item: ManagedProduct): { readonly text: string; readonly empty: boolean } | undefined {
    if (!this.totals.hasValue()) {
      return undefined;
    }
    const units = this.totals.value().find((total) => total.productId === item.id)?.available ?? 0;
    return units > 0
      ? { text: `เหลือ ${units.toLocaleString('th-TH')} ชิ้น`, empty: false }
      : { text: 'สินค้าหมด', empty: true };
  }

  search(text: string): void {
    this.query.set(text.trim());
    this.page.set(0);
  }

  /** An empty field is NaN: never for free. */
  async saveShipping(fee: number, freeFrom: number): Promise<void> {
    await this.run('บันทึกค่าจัดส่งแล้ว', async () => {
      this.shop.set(await this.api.updateShipping(fee, Number.isNaN(freeFrom) ? null : freeFrom));
    });
  }

  async setHidden(item: ManagedProduct, hidden: boolean): Promise<void> {
    const notice = hidden ? 'ซ่อนสินค้าแล้ว ลูกค้าจะไม่เห็นและซื้อไม่ได้' : 'แสดงสินค้าแล้ว';
    await this.run(notice, async () => {
      await this.api.setProductHidden(item.id, hidden);
      this.products.reload();
    });
  }

  async remove(item: ManagedProduct): Promise<void> {
    if (!confirm(`ลบสินค้า "${item.name}" ใช่หรือไม่?`)) {
      return;
    }
    await this.run('ลบสินค้าแล้ว', async () => {
      await this.api.deleteProduct(item.id);
      this.products.reload();
    });
  }

  private async run(successNotice: string, action: () => Promise<void>): Promise<void> {
    this.notice.set('');
    this.error.set('');
    try {
      await action();
      this.notice.set(successNotice);
    } catch (error) {
      this.error.set(problemMessage(error));
    }
  }
}
