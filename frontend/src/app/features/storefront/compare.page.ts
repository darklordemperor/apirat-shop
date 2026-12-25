import { HttpErrorResponse, httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ProductDetail, VariantAvailability } from '../../core/api/api.models';
import { ShopApi } from '../../core/api/shop-api';
import { ComparedProducts, MAX_COMPARED } from '../../core/compared-products';
import { formatDate } from '../../shared/format-date-time';
import { formatPriceRange, formatShipping } from '../../shared/format-price';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { RatingComponent } from '../../shared/ui/rating.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-compare-page',
  imports: [
    MallBadgeComponent,
    ProductImageComponent,
    RatingComponent,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="flex flex-wrap items-baseline justify-between gap-2">
      <h1 i18n class="text-xl font-bold text-ink-primary">เปรียบเทียบสินค้า</h1>
      @if (compared.items().length) {
        <button
          i18n
          type="button"
          class="text-sm font-medium text-brand-primary hover:underline"
          (click)="compared.clear()"
        >
          ล้างทั้งหมด
        </button>
      }
    </div>

    @if (compared.items().length === 0) {
      <div class="panel mt-4 text-center">
        <p i18n class="text-sm text-ink-muted">
          ยังไม่มีสินค้า กด “เปรียบเทียบสินค้านี้” ในหน้าสินค้าได้สูงสุด {{ max }} ชิ้น
        </p>
        <a
          i18n
          routerLink="/"
          class="mt-3 inline-block font-semibold text-brand-primary hover:underline"
          >เลือกสินค้า</a
        >
      </div>
    } @else if (loaded.error()) {
      <div class="panel mt-4 text-center" role="alert">
        <p i18n class="mb-3 text-sm text-ink-muted">โหลดสินค้าไม่สำเร็จ</p>
        <app-shop-button i18n variant="secondary" (pressed)="loaded.reload()"
          >ลองใหม่</app-shop-button
        >
      </div>
    } @else if (!loaded.hasValue()) {
      <app-skeleton class="mt-4" shape="rows" />
    } @else {
      <!-- On a phone two products fit, the others are reached by scrolling -->
      <div
        class="panel mt-4 overflow-x-auto p-0"
        tabindex="0"
        role="region"
        [attr.aria-label]="title"
      >
        <table class="w-full border-collapse text-left text-sm">
          <thead>
            <tr class="align-top">
              <td class="sticky left-0 z-10 w-22 bg-surface-card p-3"></td>
              @for (product of products(); track product.slug) {
                <th scope="col" class="min-w-36 p-3 font-normal">
                  <app-product-image
                    class="text-4xl"
                    [name]="product.name"
                    [url]="product.imageUrl"
                  />
                  <a
                    [routerLink]="['/products', product.slug]"
                    class="mt-2 line-clamp-2 font-semibold text-ink-primary hover:underline"
                    >{{ product.name }}</a
                  >
                  <button
                    type="button"
                    class="mt-1 text-xs font-medium text-brand-primary hover:underline"
                    ariaLabel="นำออก: {{ product.name }}"
                    i18n-ariaLabel
                    (click)="compared.remove(product.slug)"
                  >
                    <ng-container i18n>นำออก</ng-container>
                  </button>
                </th>
              }
            </tr>
          </thead>
          <tbody>
            <tr class="border-t border-border-subtle align-top">
              <th i18n scope="row" [class]="rowHeading">ราคา</th>
              @for (product of products(); track product.slug) {
                <td class="p-3">
                  <span class="font-bold text-brand-primary">{{ prices(product) }}</span>
                  @if (product.slug === cheapest()) {
                    <span i18n class="mt-1 block text-xs font-semibold text-ink-primary"
                      >ถูกที่สุด</span
                    >
                  }
                </td>
              }
            </tr>
            <tr class="border-t border-border-subtle align-top">
              <th i18n scope="row" [class]="rowHeading">คะแนน</th>
              @for (product of products(); track product.slug) {
                <td class="p-3">
                  @if (product.ratingCount) {
                    <app-rating [average]="product.ratingAverage" [count]="product.ratingCount" />
                  } @else {
                    <span i18n class="text-ink-muted">ยังไม่มีรีวิว</span>
                  }
                </td>
              }
            </tr>
            <tr class="border-t border-border-subtle align-top">
              <th i18n scope="row" [class]="rowHeading">ตัวเลือก</th>
              @for (product of products(); track product.slug) {
                <td class="p-3">
                  @for (group of product.optionGroups; track group.name) {
                    <p>
                      <span class="text-ink-muted">{{ group.name }}:</span>
                      {{ group.values.join(', ') }}
                    </p>
                  } @empty {
                    <span i18n class="text-ink-muted">แบบเดียว</span>
                  }
                </td>
              }
            </tr>
            @for (name of specNames(); track name) {
              <tr class="border-t border-border-subtle align-top" data-testid="spec">
                <th scope="row" [class]="rowHeading">{{ name }}</th>
                @for (product of products(); track product.slug) {
                  <td class="p-3 wrap-anywhere">{{ specValue(product, name) }}</td>
                }
              </tr>
            }
            <tr class="border-t border-border-subtle align-top">
              <th i18n scope="row" [class]="rowHeading">สต็อก</th>
              @for (product of products(); track product.slug) {
                <td class="p-3">
                  @if (product.preorderShipsOn; as day) {
                    <ng-container i18n>สั่งจองล่วงหน้า เริ่มส่ง {{ date(day) }}</ng-container>
                  } @else {
                    @switch (inStock(product)) {
                      @case (true) {
                        <ng-container i18n>มีของ</ng-container>
                      }
                      @case (false) {
                        <span i18n class="font-semibold text-danger">สินค้าหมด</span>
                      }
                      @default {
                        –
                      }
                    }
                  }
                </td>
              }
            </tr>
            <tr class="border-t border-border-subtle align-top">
              <th i18n scope="row" [class]="rowHeading">ค่าจัดส่ง</th>
              @for (product of products(); track product.slug) {
                <td class="p-3">{{ shipping(product.shop) }}</td>
              }
            </tr>
            <tr class="border-t border-border-subtle align-top">
              <th i18n scope="row" [class]="rowHeading">ร้าน</th>
              @for (product of products(); track product.slug) {
                <td class="p-3">
                  <a [routerLink]="['/shops', product.shop.id]" class="hover:underline">{{
                    product.shop.name
                  }}</a>
                  @if (product.shop.mall) {
                    <app-mall-badge class="ml-1" />
                  }
                </td>
              }
            </tr>
          </tbody>
        </table>
      </div>
      @if (missing()) {
        <p i18n class="mt-3 text-sm text-ink-muted" role="status">
          สินค้า {{ missing() }} ชิ้นไม่มีขายแล้ว
        </p>
      }
    }
  `,
})
export class ComparePageComponent {
  private readonly api = inject(ShopApi);
  protected readonly compared = inject(ComparedProducts);
  protected readonly max = MAX_COMPARED;
  protected readonly title = $localize`เปรียบเทียบสินค้า`;
  protected readonly rowHeading =
    'sticky left-0 z-10 w-22 bg-surface-card p-3 text-xs font-semibold text-ink-muted';

  /** Taking one out loads nothing: the others are still there. */
  private readonly wanted = this.compared.items();
  protected readonly loaded = resource({
    loader: () => Promise.all(this.wanted.map((slug) => this.load(slug))),
  });
  readonly products = computed(() => {
    const kept = this.compared.items();
    return (this.loaded.hasValue() ? this.loaded.value() : []).filter(
      (product) => product !== null && kept.includes(product.slug),
    ) as ProductDetail[];
  });
  /** The shop no longer sells them. */
  readonly missing = computed(() =>
    this.loaded.hasValue() ? this.loaded.value().filter((product) => product === null).length : 0,
  );

  private readonly stock = httpResource<readonly VariantAvailability[]>(() => {
    const products = this.loaded.hasValue() ? this.loaded.value() : [];
    const variantIds = products.flatMap((product) => product?.variants.map(({ id }) => id) ?? []);
    return variantIds.length
      ? { url: '/api/v1/inventory/availability', params: { variantIds } }
      : undefined;
  });

  /** Null when there is nothing to choose between. */
  readonly cheapest = computed(() => {
    const [first, second] = this.products()
      .map((product) => ({ slug: product.slug, price: lowestPrice(product) }))
      .sort((a, b) => a.price - b.price);
    return second && first.price < second.price ? first.slug : null;
  });

  /** Every fact that at least one of them has. Shops write "Color" and "color". */
  readonly specNames = computed(() => {
    const names = this.products().flatMap(({ specs }) => specs.map(({ name }) => name));
    return names.filter((name, i) => names.findIndex((other) => sameName(name, other)) === i);
  });

  protected readonly date = formatDate;
  protected readonly shipping = formatShipping;

  protected prices(product: ProductDetail): string {
    return formatPriceRange(
      lowestPrice(product),
      Math.max(...product.variants.map(({ price }) => price)),
    );
  }

  protected specValue({ specs }: ProductDetail, name: string): string {
    return specs.find((spec) => sameName(spec.name, name))?.value ?? '–';
  }

  /** Undefined until stock is known. */
  protected inStock({ variants }: ProductDetail): boolean | undefined {
    return this.stock.hasValue()
      ? this.stock
          .value()
          .some(
            ({ variantId, available }) =>
              available > 0 && variants.some(({ id }) => id === variantId),
          )
      : undefined;
  }

  private async load(slug: string): Promise<ProductDetail | null> {
    try {
      return await this.api.getProduct(slug);
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) {
        this.compared.remove(slug);
        return null;
      }
      throw error;
    }
  }
}

function sameName(a: string, b: string): boolean {
  return a.toLowerCase() === b.toLowerCase();
}

function lowestPrice(product: ProductDetail): number {
  return Math.min(...product.variants.map(({ price }) => price));
}
