import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Category, Page, ProductCard } from '../../core/api/api.models';
import { formatPriceRange } from '../../shared/format-price';
import { productInitial } from '../../shared/product-initial';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

const PAGE_SIZE = 20;

@Component({
  selector: 'app-storefront-page',
  imports: [MallBadgeComponent, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-6">
      <!-- Permitted gradient element #2: Promotional Hero Banner -->
      <div
        class="rounded-2xl bg-linear-to-r from-brand-violet to-brand-pink p-6 text-white shadow-sm md:p-8"
      >
        <h1 class="text-2xl font-bold tracking-tight md:text-3xl">
          ช้อปหลายร้านในที่เดียวกับ Apirat Shop
        </h1>
        <p class="mt-2 text-sm text-white/90 md:text-base">เลือกสินค้าจากร้านค้าที่ผ่านการอนุมัติแล้วทุกร้าน</p>
      </div>

      <form
        role="search"
        class="flex flex-wrap gap-2"
        (submit)="$event.preventDefault(); navigate({ q: search.value || null })"
      >
        <input
          #search
          type="search"
          name="q"
          aria-label="ค้นหาสินค้าหรือร้านค้า"
          placeholder="ค้นหาสินค้าหรือร้านค้า"
          class="field-input min-w-0 flex-1"
          [value]="query().get('q') ?? ''"
        />
        <app-shop-button type="submit">ค้นหา</app-shop-button>
        <select
          aria-label="เรียงลำดับ"
          class="field-input sm:w-auto"
          (change)="navigate({ sort: sort.value })"
          #sort
        >
          @for (option of sortOptions; track option.value) {
            <option [value]="option.value" [selected]="option.value === query().get('sort')">
              {{ option.label }}
            </option>
          }
        </select>
      </form>

      <nav aria-label="หมวดหมู่สินค้า" class="flex gap-2 overflow-x-auto pb-1 text-sm">
        <button type="button" [class]="chipClass(null)" (click)="navigate({ category: null })">
          ทั้งหมด
        </button>
        @if (categories.hasValue()) {
          @for (category of categories.value(); track category.id) {
            <button
              type="button"
              [class]="chipClass(category.slug)"
              (click)="navigate({ category: category.slug })"
            >
              {{ category.name }}
            </button>
          }
        }
      </nav>

      @if (products.error()) {
        <div class="panel text-center text-sm text-ink-muted" role="alert">
          <p>โหลดสินค้าไม่สำเร็จ</p>
          <div class="mt-3">
            <app-shop-button variant="secondary" (pressed)="products.reload()">
              ลองใหม่
            </app-shop-button>
          </div>
        </div>
      } @else if (products.hasValue()) {
        <p class="text-xs text-ink-muted">พบ {{ products.value().totalItems }} รายการ</p>
        <!-- Mobile-first product grid: 2 cols mobile, 3 cols tablet, 5 cols desktop -->
        <div
          data-testid="product-grid"
          class="grid grid-cols-2 gap-3 md:grid-cols-3 md:gap-4 xl:grid-cols-5"
        >
          @for (item of products.value().items; track item.id) {
            <article
              class="relative flex flex-col rounded-2xl border border-border-subtle bg-surface-card p-3.5 transition-shadow hover:shadow-sm"
            >
              <div
                aria-hidden="true"
                class="flex aspect-square items-center justify-center rounded-xl bg-surface-canvas text-3xl font-bold text-brand-violet/40"
              >
                {{ initial(item.name) }}
              </div>
              <a
                [routerLink]="['/products', item.slug]"
                class="mt-2.5 line-clamp-2 text-sm font-semibold text-ink-primary after:absolute after:inset-0 hover:underline"
              >
                {{ item.name }}
              </a>
              <p class="mt-1 truncate text-xs text-ink-muted">
                @if (item.mall) {
                  <app-mall-badge />
                }
                {{ item.shopName }}
                @if (item.variantCount > 1) {
                  · {{ item.variantCount }} ตัวเลือก
                }
              </p>
              <p class="mt-auto pt-2 text-sm font-bold text-brand-violet">
                {{ priceRange(item) }}
              </p>
            </article>
          } @empty {
            <p class="panel col-span-full text-center text-sm text-ink-muted">
              ไม่พบสินค้าที่ตรงกับเงื่อนไข
            </p>
          }
        </div>

        @if (products.value().totalPages > 1) {
          <nav aria-label="หน้าสินค้า" class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="goToPage(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ products.value().totalPages }}</span>
            <app-shop-button
              variant="secondary"
              [disabled]="page() + 1 >= products.value().totalPages"
              (pressed)="goToPage(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </nav>
        }
      } @else {
        <p class="text-center text-sm text-ink-muted" role="status">กำลังโหลดสินค้า…</p>
      }
    </section>
  `,
})
export class StorefrontPageComponent {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly sortOptions = [
    { value: 'NEWEST', label: 'มาใหม่' },
    { value: 'PRICE_ASC', label: 'ราคาต่ำ → สูง' },
    { value: 'PRICE_DESC', label: 'ราคาสูง → ต่ำ' },
  ] as const;

  // Filters live in the URL so results can be shared, bookmarked and rendered on the server
  readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  readonly initial = productInitial;
  readonly page = computed(() => Math.max(0, Math.trunc(Number(this.query().get('page')) || 0)));

  readonly categories = httpResource<readonly Category[]>(() => '/api/v1/categories');
  readonly products = httpResource<Page<ProductCard>>(() => {
    const params: Record<string, string | number> = { page: this.page(), size: PAGE_SIZE };
    for (const key of ['q', 'category'] as const) {
      const value = this.query().get(key);
      if (value) {
        params[key] = value;
      }
    }
    const sort = this.query().get('sort');
    if (this.sortOptions.some((option) => option.value === sort)) {
      params['sort'] = sort!;
    }
    return { url: '/api/v1/products', params };
  });

  priceRange(item: ProductCard): string {
    return formatPriceRange(item.minPrice, item.maxPrice);
  }

  chipClass(slug: string | null): string {
    const base = 'shrink-0 rounded-full border px-3 py-1.5 font-medium ';
    return this.query().get('category') === slug
      ? base + 'border-brand-violet text-brand-violet'
      : base + 'border-border-subtle bg-surface-card text-ink-muted hover:text-ink-primary';
  }

  /** Changing a filter always returns to the first page. */
  navigate(queryParams: Record<string, string | number | null>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { page: null, ...queryParams },
      queryParamsHandling: 'merge',
    });
  }

  goToPage(page: number): void {
    this.navigate({ page: page === 0 ? null : page });
  }
}
