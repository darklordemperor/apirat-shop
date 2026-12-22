import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { Category, Page, ProductCard } from '../../core/api/api.models';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { ProductGridComponent } from './product-grid.component';
import { knownSort, pageNumber, PRODUCT_PAGE_SIZE, PRODUCT_SORT_OPTIONS } from './product-sort';

@Component({
  selector: 'app-storefront-page',
  imports: [ProductGridComponent, ShopButtonComponent],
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
          class="field-select sm:w-44"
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

      <nav
        aria-label="หมวดหมู่สินค้า"
        class="-mx-4 flex gap-2 scroll-row px-4 text-sm sm:mx-0 sm:flex-wrap sm:px-0"
      >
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
        <app-product-grid
          [products]="products.value()"
          [page]="page()"
          (pageChange)="goToPage($event)"
        />
      } @else {
        <p class="text-center text-sm text-ink-muted" role="status">กำลังโหลดสินค้า…</p>
      }
    </section>
  `,
})
export class StorefrontPageComponent {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  readonly sortOptions = PRODUCT_SORT_OPTIONS;

  // Filters live in the URL so results can be shared, bookmarked and rendered on the server
  readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  readonly page = computed(() => pageNumber(this.query().get('page')));

  readonly categories = httpResource<readonly Category[]>(() => '/api/v1/categories');
  readonly products = httpResource<Page<ProductCard>>(() => {
    const params: Record<string, string | number> = { page: this.page(), size: PRODUCT_PAGE_SIZE };
    for (const key of ['q', 'category'] as const) {
      const value = this.query().get(key);
      if (value) {
        params[key] = value;
      }
    }
    const sort = knownSort(this.query().get('sort'));
    if (sort) {
      params['sort'] = sort;
    }
    return { url: '/api/v1/products', params };
  });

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
