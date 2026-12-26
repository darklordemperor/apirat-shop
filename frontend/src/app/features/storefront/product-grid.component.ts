import { isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  output,
  PLATFORM_ID,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { Page, ProductCard } from '../../core/api/api.models';
import { WishlistStore } from '../../core/wishlist.store';
import { formatPriceRange } from '../../shared/format-price';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { RatingComponent } from '../../shared/ui/rating.component';
import { RegularPriceComponent } from '../../shared/ui/regular-price.component';
import { SaleLeftComponent } from '../../shared/ui/sale-left.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { WishButtonComponent } from '../../shared/ui/wish-button.component';

/** One page of product cards with its paging buttons. */
@Component({
  selector: 'app-product-grid',
  imports: [
    MallBadgeComponent,
    ProductImageComponent,
    RatingComponent,
    RegularPriceComponent,
    RouterLink,
    SaleLeftComponent,
    ShopButtonComponent,
    WishButtonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-6' },
  template: `
    <p i18n class="text-xs text-ink-muted">พบ {{ products().totalItems }} รายการ</p>
    @if (wishlist.error()) {
      <p class="text-sm text-danger" role="alert">{{ wishlist.error() }}</p>
    }
    <!-- Mobile-first product grid: 2 cols mobile, 3 cols tablet, 5 cols desktop -->
    <div
      data-testid="product-grid"
      class="grid grid-cols-2 gap-3 md:grid-cols-3 md:gap-4 xl:grid-cols-5"
    >
      @for (item of products().items; track item.id) {
        <article
          class="relative flex flex-col rounded-2xl border border-border-subtle bg-surface-card p-3.5 transition-shadow hover:shadow-sm"
        >
          @let soldOut = isSoldOut(item);
          <div class="relative">
            <app-product-image
              class="text-3xl"
              [class.opacity-50]="soldOut"
              [name]="item.name"
              [url]="item.imageUrl"
              [lazy]="true"
            />
            @if (soldOut) {
              <span
                i18n
                class="absolute bottom-2 left-2 rounded-lg bg-ink-primary px-2 py-1 text-xs font-semibold text-surface-card"
                data-testid="sold-out"
                >สินค้าหมด</span
              >
            } @else if (item.preorderShipsOn) {
              <span
                i18n
                class="absolute bottom-2 left-2 rounded-lg bg-brand-accent px-2 py-1 text-xs font-semibold text-brand-primary"
                data-testid="preorder"
                >สั่งจอง</span
              >
            } @else if (item.onSale) {
              <span
                class="absolute bottom-2 left-2 rounded-lg bg-brand-accent px-2 py-1 text-xs font-semibold text-brand-primary"
                data-testid="on-sale"
              >
                @if (item.sale?.quantity) {
                  Flash Sale
                } @else {
                  <ng-container i18n>ลดราคา</ng-container>
                }
              </span>
            }
          </div>
          <!-- Above the product link, which covers the whole card -->
          <app-wish-button
            class="absolute top-5 right-5 z-10"
            [productId]="item.id"
            [name]="item.name"
          />
          <a
            [routerLink]="['/products', item.slug]"
            class="mt-2.5 line-clamp-2 min-h-6 text-sm font-semibold text-ink-primary after:absolute after:inset-0 hover:underline"
          >
            {{ item.name }}
          </a>
          <p class="mt-1 truncate text-xs text-ink-muted">
            @if (showShop()) {
              @if (item.mall) {
                <app-mall-badge class="mr-1" />
              }
              <!-- Above the product link too -->
              <a [routerLink]="['/shops', item.shopId]" class="relative z-10 hover:underline">{{
                item.shopName
              }}</a>
            }
            @if (item.variantCount > 1) {
              @if (showShop()) {
                ·
              }
              <ng-container i18n>{{ item.variantCount }} ตัวเลือก</ng-container>
            }
          </p>
          <app-rating
            class="mt-1 text-xs"
            [average]="item.ratingAverage"
            [count]="item.ratingCount"
          />
          <p class="mt-auto pt-2 text-sm font-bold text-brand-primary">
            {{ priceRange(item) }}
            @if (item.regularMinPrice > item.minPrice) {
              <app-regular-price class="text-xs" [amount]="item.regularMinPrice" />
            }
          </p>
          @if (item.sale; as sale) {
            <app-sale-left class="mt-1" [sale]="sale" />
          }
        </article>
      } @empty {
        <p class="panel col-span-full text-center text-sm text-ink-muted">{{ emptyText() }}</p>
      }
    </div>

    @if (products().totalPages > 1) {
      <nav
        aria-label="หน้าสินค้า"
        i18n-aria-label
        class="flex items-center justify-center gap-3 text-sm"
      >
        <app-shop-button
          i18n
          variant="secondary"
          [disabled]="page() === 0"
          (pressed)="pageChange.emit(page() - 1)"
        >
          ก่อนหน้า
        </app-shop-button>
        <span>{{ page() + 1 }} / {{ products().totalPages }}</span>
        <app-shop-button
          i18n
          variant="secondary"
          [disabled]="page() + 1 >= products().totalPages"
          (pressed)="pageChange.emit(page() + 1)"
        >
          ถัดไป
        </app-shop-button>
      </nav>
    }
  `,
})
export class ProductGridComponent {
  readonly products = input.required<Page<ProductCard>>();
  /** Zero-based. */
  readonly page = input.required<number>();
  /** Off on the page of one shop, where the name would be on every card. */
  readonly showShop = input(true);
  readonly emptyText = input($localize`ไม่พบสินค้าที่ตรงกับเงื่อนไข`);
  readonly pageChange = output<number>();
  protected readonly wishlist = inject(WishlistStore);

  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  /** Stock changes all the time, so it is read in the browser and never becomes part of the SSR page. */
  private readonly inStock = httpResource<readonly string[]>(() => {
    const productIds = this.products().items.map((item) => item.id);
    return this.isBrowser && productIds.length > 0
      ? { url: '/api/v1/inventory/in-stock', params: { productIds } }
      : undefined;
  });

  /** False while the stock is not known: the product page has the final word. */
  isSoldOut(item: ProductCard): boolean {
    return this.inStock.hasValue() && !this.inStock.value().includes(item.id);
  }

  priceRange(item: ProductCard): string {
    return formatPriceRange(item.minPrice, item.maxPrice);
  }
}
