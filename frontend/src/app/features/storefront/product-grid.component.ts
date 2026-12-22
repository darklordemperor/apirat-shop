import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Page, ProductCard } from '../../core/api/api.models';
import { formatPriceRange } from '../../shared/format-price';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

/** One page of product cards with its paging buttons. */
@Component({
  selector: 'app-product-grid',
  imports: [MallBadgeComponent, ProductImageComponent, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-6' },
  template: `
    <p class="text-xs text-ink-muted">พบ {{ products().totalItems }} รายการ</p>
    <!-- Mobile-first product grid: 2 cols mobile, 3 cols tablet, 5 cols desktop -->
    <div
      data-testid="product-grid"
      class="grid grid-cols-2 gap-3 md:grid-cols-3 md:gap-4 xl:grid-cols-5"
    >
      @for (item of products().items; track item.id) {
        <article
          class="relative flex flex-col rounded-2xl border border-border-subtle bg-surface-card p-3.5 transition-shadow hover:shadow-sm"
        >
          <app-product-image
            class="text-3xl"
            [name]="item.name"
            [url]="item.imageUrl"
            [lazy]="true"
          />
          <a
            [routerLink]="['/products', item.slug]"
            class="mt-2.5 line-clamp-2 text-sm font-semibold text-ink-primary after:absolute after:inset-0 hover:underline"
          >
            {{ item.name }}
          </a>
          <p class="mt-1 truncate text-xs text-ink-muted">
            @if (showShop()) {
              @if (item.mall) {
                <app-mall-badge />
              }
              <!-- Above the product link, which covers the whole card -->
              <a [routerLink]="['/shops', item.shopId]" class="relative z-10 hover:underline">{{
                item.shopName
              }}</a>
            }
            @if (item.variantCount > 1) {
              @if (showShop()) {
                ·
              }
              {{ item.variantCount }} ตัวเลือก
            }
          </p>
          <p class="mt-auto pt-2 text-sm font-bold text-brand-violet">{{ priceRange(item) }}</p>
        </article>
      } @empty {
        <p class="panel col-span-full text-center text-sm text-ink-muted">{{ emptyText() }}</p>
      }
    </div>

    @if (products().totalPages > 1) {
      <nav aria-label="หน้าสินค้า" class="flex items-center justify-center gap-3 text-sm">
        <app-shop-button
          variant="secondary"
          [disabled]="page() === 0"
          (pressed)="pageChange.emit(page() - 1)"
        >
          ก่อนหน้า
        </app-shop-button>
        <span>{{ page() + 1 }} / {{ products().totalPages }}</span>
        <app-shop-button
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
  readonly emptyText = input('ไม่พบสินค้าที่ตรงกับเงื่อนไข');
  readonly pageChange = output<number>();

  priceRange(item: ProductCard): string {
    return formatPriceRange(item.minPrice, item.maxPrice);
  }
}
