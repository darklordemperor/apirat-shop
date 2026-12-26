import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { Banner, Category, ProductPage } from '../../core/api/api.models';
import { PageMeta } from '../../core/page-meta';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { BannersComponent } from './banners.component';
import { CategoryChipsComponent } from './category-chips.component';
import { FlashSaleComponent } from './flash-sale.component';
import { OptionFilterComponent, SearchParams } from './option-filter.component';
import { knownPrice, priceRange } from './price-filter';
import { ProductGridComponent } from './product-grid.component';
import {
  BEST_MATCH,
  knownSort,
  pageNumber,
  PRODUCT_PAGE_SIZE,
  PRODUCT_SORT_OPTIONS,
} from './product-sort';
import { RecentlyViewedComponent } from './recently-viewed.component';
import { RecommendationsComponent } from './recommendations.component';
import { SearchBoxComponent } from './search-box.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const FILTERS = [
  'q',
  'category',
  'minPrice',
  'maxPrice',
  'minStars',
  'ready',
  'mall',
  'flash',
  'option',
  'sort',
] as const;
/** The least number of stars to choose from. */
const STARS = [4, 3] as const;

@Component({
  selector: 'app-storefront-page',
  imports: [
    BannersComponent,
    CategoryChipsComponent,
    FlashSaleComponent,
    OnlyCharactersDirective,
    OptionFilterComponent,
    ProductGridComponent,
    RecentlyViewedComponent,
    RecommendationsComponent,
    SearchBoxComponent,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-6">
      @if (banners.hasValue() && banners.value().length > 0) {
        <h1 i18n class="sr-only">ช้อปหลายร้านในที่เดียวกับ Apirat Shop</h1>
        <app-banners [banners]="banners.value()" />
      } @else {
        <!-- Brand fill #2: Promotional Hero Banner -->
        <div class="rounded-2xl bg-brand-fill p-6 text-white shadow-sm md:p-8">
          <h1 i18n class="text-2xl font-bold tracking-tight md:text-3xl">
            ช้อปหลายร้านในที่เดียวกับ Apirat Shop
          </h1>
          <p i18n class="mt-2 text-sm text-white/90 md:text-base">
            เลือกสินค้าจากร้านค้าที่ผ่านการอนุมัติแล้วทุกร้าน
          </p>
        </div>
      }

      <form
        role="search"
        class="flex flex-wrap gap-2"
        (submit)="
          $event.preventDefault();
          search.remember();
          navigate({
            q: search.text() || null,
            sort: null,
            option: null,
            ...priceRange(minPrice.value, maxPrice.value),
          })
        "
        #filters
      >
        <app-search-box
          #search
          [value]="query().get('q') ?? ''"
          (categoryPicked)="navigate({ q: null, category: $event, option: null })"
          (searched)="search.remember(); navigate({ q: $event, sort: null, option: null })"
        />
        <app-shop-button i18n type="submit">ค้นหา</app-shop-button>
        <select
          aria-label="เรียงลำดับ"
          i18n-aria-label
          class="field-select sm:w-44"
          (change)="navigate({ sort: sort.value })"
          #sort
        >
          @for (option of sortOptions(); track option.value) {
            <option [value]="option.value" [selected]="option.value === query().get('sort')">
              {{ option.label }}
            </option>
          }
        </select>
        <div class="flex w-full flex-wrap items-center gap-2 text-sm">
          <span i18n class="text-ink-muted">ราคา</span>
          <input
            #minPrice
            type="number"
            appOnly="decimal"
            min="0"
            step="0.01"
            aria-label="ราคาต่ำสุด"
            i18n-aria-label
            placeholder="ต่ำสุด"
            i18n-placeholder
            class="field-input w-24"
            [value]="query().get('minPrice') ?? ''"
          />
          <span class="text-ink-muted">–</span>
          <input
            #maxPrice
            type="number"
            appOnly="decimal"
            min="0"
            step="0.01"
            aria-label="ราคาสูงสุด"
            i18n-aria-label
            placeholder="สูงสุด"
            i18n-placeholder
            class="field-input w-24"
            [value]="query().get('maxPrice') ?? ''"
          />
          <app-shop-button i18n type="submit" variant="secondary">ใช้ช่วงราคา</app-shop-button>
          <select
            #stars
            aria-label="คะแนนรีวิว"
            i18n-aria-label
            class="field-select w-40"
            (change)="navigate({ minStars: stars.value || null })"
          >
            <option i18n value="" [selected]="minStars() === null">ทุกคะแนน</option>
            @for (least of starChoices; track least) {
              <option i18n [value]="least" [selected]="least === minStars()">
                {{ least }} ดาวขึ้นไป
              </option>
            }
          </select>
          <label class="flex items-center gap-2 px-1 py-2 font-medium">
            <input
              #ready
              type="checkbox"
              class="size-4 accent-brand-primary"
              [checked]="readyOnly()"
              (change)="navigate({ ready: ready.checked ? 'true' : null })"
            />
            <ng-container i18n>พร้อมส่ง</ng-container>
          </label>
          <label class="flex items-center gap-2 px-1 py-2 font-medium">
            <input
              #mall
              type="checkbox"
              class="size-4 accent-brand-primary"
              [checked]="mallOnly()"
              (change)="navigate({ mall: mall.checked ? 'true' : null })"
            />
            <ng-container i18n>เฉพาะ Apirat Mall</ng-container>
          </label>
          @if (filtered()) {
            <button
              i18n
              type="button"
              class="px-1 py-2 font-medium text-brand-primary hover:underline"
              (click)="filters.reset(); clearFilters()"
            >
              ล้างตัวกรอง
            </button>
          }
        </div>
      </form>

      <app-category-chips
        [categories]="categories.hasValue() ? categories.value() : []"
        [selected]="query().get('category')"
        (picked)="navigate({ category: $event, option: null })"
      />
      @if (offersOptions()) {
        <app-option-filter
          [search]="searched()"
          [chosen]="options()"
          (chosenChange)="navigate({ option: $event })"
        />
      }

      @if (showsFlashSale()) {
        <app-flash-sale />
      } @else if (flashOnly()) {
        <h2 i18n class="text-lg font-bold text-brand-primary">Flash Sale ที่กำลังลดราคา</h2>
      }

      @if (products.error()) {
        <div class="panel text-center text-sm text-ink-muted" role="alert">
          <p i18n>โหลดสินค้าไม่สำเร็จ</p>
          <div class="mt-3">
            <app-shop-button i18n variant="secondary" (pressed)="products.reload()">
              ลองใหม่
            </app-shop-button>
          </div>
        </div>
      } @else if (products.hasValue() && flashSaleKnown()) {
        @if (products.value().approximate) {
          <p i18n class="panel text-sm" role="status">
            ไม่พบ “{{ query().get('q') }}” แสดงสินค้าที่ชื่อใกล้เคียงแทน
          </p>
        }
        <app-product-grid
          [products]="products.value()"
          [page]="page()"
          (pageChange)="goToPage($event)"
        />
      } @else {
        <app-skeleton shape="products" [count]="10" />
      }
      <!-- Below the products: only the browser knows whose they are, and above they would push the page down -->
      @if (showsFlashSale()) {
        <app-recently-viewed />
        <app-recommendations />
      }
    </section>
  `,
})
export class StorefrontPageComponent {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  // Filters live in the URL so results can be shared, bookmarked and rendered on the server
  readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  readonly sortOptions = computed(() =>
    this.query().get('q') ? [BEST_MATCH, ...PRODUCT_SORT_OPTIONS] : PRODUCT_SORT_OPTIONS,
  );
  readonly page = computed(() => pageNumber(this.query().get('page')));
  readonly mallOnly = computed(() => this.query().get('mall') === 'true');
  readonly readyOnly = computed(() => this.query().get('ready') === 'true');
  readonly starChoices = STARS;
  readonly minStars = computed(
    () => STARS.find((stars) => String(stars) === this.query().get('minStars')) ?? null,
  );
  /** Like "Size:M". Anything else would be an error for the catalog. */
  readonly options = computed(
    () =>
      this.query()
        .getAll('option')
        .filter((option) => /^[^:]+:./.test(option)),
    { equal: sameTexts },
  );
  /** Over all products the choices would be a jumble. */
  readonly offersOptions = computed(
    () => this.query().has('q') || this.query().has('category') || this.options().length > 0,
  );
  readonly flashOnly = computed(() => this.query().get('flash') === 'true');
  readonly filtered = computed(() => FILTERS.some((key) => this.query().has(key)));
  readonly priceRange = priceRange;

  readonly showsFlashSale = computed(() => !this.filtered() && this.page() === 0);
  private readonly flashSale = viewChild(FlashSaleComponent);
  /** The products wait for what comes above them. */
  readonly flashSaleKnown = computed(
    () => !this.showsFlashSale() || this.flashSale()?.products.status() !== 'loading',
  );

  readonly banners = httpResource<readonly Banner[]>(() => '/api/v1/banners');
  readonly categories = httpResource<readonly Category[]>(() => '/api/v1/categories');
  readonly products = httpResource<ProductPage>(() => {
    const params: Record<string, string | number | readonly string[]> = {
      ...this.searched(),
      page: this.page(),
      size: PRODUCT_PAGE_SIZE,
    };
    if (this.options().length) {
      params['option'] = this.options();
    }
    const sort = knownSort(this.query().get('sort'));
    if (sort) {
      params['sort'] = sort;
    }
    return { url: '/api/v1/products', params };
  });
  /** Without the options, the order and the page. */
  readonly searched = computed<SearchParams>(() => {
    const params: Record<string, string | number> = {};
    for (const key of ['q', 'category'] as const) {
      const value = this.query().get(key);
      if (value) {
        params[key] = value;
      }
    }
    for (const key of ['minPrice', 'maxPrice'] as const) {
      const price = knownPrice(this.query().get(key));
      if (price) {
        params[key] = price;
      }
    }
    if (this.mallOnly()) {
      params['mall'] = 'true';
    }
    if (this.flashOnly()) {
      params['flash'] = 'true';
    }
    if (this.readyOnly()) {
      params['ready'] = 'true';
    }
    const minStars = this.minStars();
    if (minStars) {
      params['minStars'] = minStars;
    }
    return params;
  });

  constructor() {
    const meta = inject(PageMeta);
    effect(() => {
      const category = this.query().get('category');
      meta.describe({
        title: 'Apirat Shop',
        description: $localize`ช้อปสินค้าจากร้านค้าที่ผ่านการอนุมัติหลายร้านในที่เดียว`,
        path: category ? `/?category=${encodeURIComponent(category)}` : '/',
      });
    });
  }

  /** Changing a filter always returns to the first page. */
  navigate(queryParams: Record<string, string | number | readonly string[] | null>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { page: null, ...queryParams },
      queryParamsHandling: 'merge',
    });
  }

  clearFilters(): void {
    this.navigate(Object.fromEntries(FILTERS.map((key) => [key, null])));
  }

  goToPage(page: number): void {
    this.navigate({ page: page === 0 ? null : page });
  }
}

function sameTexts(a: readonly string[], b: readonly string[]): boolean {
  return a.length === b.length && a.every((text, i) => text === b[i]);
}
