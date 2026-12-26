import { isPlatformBrowser } from '@angular/common';
import { HttpErrorResponse, httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  linkedSignal,
  PLATFORM_ID,
  RESPONSE_INIT,
  signal,
  untracked,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { ProductDetail, VariantAvailability } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { PageMeta } from '../../core/page-meta';
import { ProductViewsService } from '../../core/product-views';
import { RecentlyViewed } from '../../core/recently-viewed';
import { WishlistStore } from '../../core/wishlist.store';
import { formatDate, formatDateTime } from '../../shared/format-date-time';
import { formatPrice, formatShipping } from '../../shared/format-price';
import { CountdownComponent } from '../../shared/ui/countdown.component';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ReportContentComponent } from '../../shared/ui/report-content.component';
import { ShopHolidayComponent } from '../../shared/ui/shop-holiday.component';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { RatingComponent } from '../../shared/ui/rating.component';
import { RegularPriceComponent } from '../../shared/ui/regular-price.component';
import { SaleLeftComponent } from '../../shared/ui/sale-left.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { WishButtonComponent } from '../../shared/ui/wish-button.component';
import { CompareButtonComponent } from './compare-button.component';
import { RecentlyViewedComponent } from './recently-viewed.component';
import { RecommendationsComponent } from './recommendations.component';
import { CouponOffersComponent } from '../coupons/coupon-offers.component';
import { ProductBundlesComponent } from './product-bundles.component';
import { ProductFactsComponent } from './product-facts.component';
import { ProductQuestionsComponent } from './product-questions.component';
import { ProductReviewsComponent } from './product-reviews.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-product-detail-page',
  imports: [
    CompareButtonComponent,
    CountdownComponent,
    MallBadgeComponent,
    OnlyCharactersDirective,
    CouponOffersComponent,
    ProductBundlesComponent,
    ProductFactsComponent,
    ProductImageComponent,
    ProductQuestionsComponent,
    ProductReviewsComponent,
    RatingComponent,
    RecentlyViewedComponent,
    RecommendationsComponent,
    ReportContentComponent,
    ShopHolidayComponent,
    RegularPriceComponent,
    RouterLink,
    SaleLeftComponent,
    ShopButtonComponent,
    SkeletonComponent,
    WishButtonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a i18n routerLink="/" class="text-sm font-medium text-brand-primary hover:underline">
      ← กลับหน้าร้าน
    </a>

    @if (product.hasValue()) {
      @let item = product.value();
      <article class="panel mt-3 grid gap-6 md:grid-cols-2">
        <div class="space-y-3">
          @if (showsVideo() && item.videoUrl; as video) {
            <video
              class="aspect-square w-full rounded-xl bg-black"
              controls
              playsinline
              preload="metadata"
              aria-label="วิดีโอสินค้า"
              i18n-aria-label
              data-testid="product-video"
              [src]="video"
            ></video>
          } @else {
            <app-product-image class="text-7xl" [name]="item.name" [url]="pictureUrl()" />
          }
          @if (pictures().length > 1 || item.videoUrl) {
            <ul class="flex flex-wrap gap-2" data-testid="gallery">
              @for (url of pictures(); track url) {
                <li>
                  <button
                    type="button"
                    class="block rounded-xl border-2 p-0.5"
                    [class]="
                      !showsVideo() && url === pictureUrl()
                        ? 'border-brand-primary'
                        : 'border-transparent'
                    "
                    ariaLabel="ดูรูปที่ {{ $index + 1 }}"
                    i18n-ariaLabel
                    [attr.aria-pressed]="!showsVideo() && url === pictureUrl()"
                    (click)="shownPicture.set(url); showsVideo.set(false)"
                  >
                    <app-product-image class="w-14" name="" [url]="url" [lazy]="true" />
                  </button>
                </li>
              }
              @if (item.videoUrl) {
                <li>
                  <button
                    type="button"
                    class="block rounded-xl border-2 p-0.5"
                    [class]="showsVideo() ? 'border-brand-primary' : 'border-transparent'"
                    aria-label="ดูวิดีโอ"
                    i18n-aria-label
                    [attr.aria-pressed]="showsVideo()"
                    (click)="showsVideo.set(true)"
                  >
                    <span
                      class="flex aspect-square w-14 items-center justify-center rounded-xl bg-surface-canvas text-xl text-brand-primary"
                      aria-hidden="true"
                      >▶</span
                    >
                  </button>
                </li>
              }
            </ul>
          }
        </div>

        <div class="space-y-5">
          <div>
            <p class="text-xs font-medium text-ink-muted" data-testid="category">
              @if (item.parentCategory; as parent) {
                <a
                  routerLink="/"
                  [queryParams]="{ category: parent.slug }"
                  class="hover:underline"
                  >{{ parent.name }}</a
                >
                ›
              }
              <a
                routerLink="/"
                [queryParams]="{ category: item.category.slug }"
                class="hover:underline"
                >{{ item.category.name }}</a
              >
            </p>
            <div class="mt-1 flex items-start justify-between gap-3">
              <h1 class="text-xl font-bold text-ink-primary">{{ item.name }}</h1>
              <app-wish-button [productId]="item.id" [name]="item.name" />
            </div>
            <app-rating class="text-sm" [average]="rating().average" [count]="rating().count" />
            @if (wishlist.error()) {
              <p class="text-sm text-danger" role="alert">{{ wishlist.error() }}</p>
            }
            <p data-testid="product-price" class="mt-2 text-2xl font-bold text-brand-primary">
              @if (selectedVariant(); as variant) {
                {{ price(variant.price) }}
                @if (variant.regularPrice; as regular) {
                  <app-regular-price class="ml-1 text-base" [amount]="regular" />
                }
              } @else {
                <ng-container i18n>ไม่มีตัวเลือกนี้</ng-container>
              }
            </p>
            @if (selectedVariant()?.regularPrice && item.sale; as sale) {
              <div class="mt-1 max-w-xs space-y-1 text-sm" data-testid="sale">
                <p>
                  <span class="discount mr-1 font-semibold">
                    @if (sale.quantity) {
                      Flash Sale
                    } @else {
                      <ng-container i18n>ลดราคา</ng-container>
                    }
                  </span>
                  <ng-container i18n>ถึง {{ dateTime(sale.endsAt) }}</ng-container>
                </p>
                <p class="text-ink-muted">
                  <ng-container i18n>จบใน </ng-container>
                  <app-countdown
                    class="font-semibold text-brand-primary"
                    [until]="sale.endsAt"
                    (finished)="product.reload()"
                  />
                </p>
                <app-sale-left [sale]="sale" />
                @if (sale.perCustomer) {
                  <p i18n class="text-xs text-ink-muted">
                    ซื้อราคานี้ได้คนละไม่เกิน {{ sale.perCustomer }} ชิ้น
                  </p>
                }
              </div>
            }
          </div>

          @if (item.preorderShipsOn; as day) {
            <p
              class="rounded-xl bg-brand-accent p-3 text-sm text-brand-primary"
              data-testid="preorder"
            >
              <span i18n class="block font-semibold">สั่งจองล่วงหน้า · ร้านเริ่มส่ง {{ date(day) }}</span>
              <ng-container i18n>ชำระเงินตอนสั่ง และยกเลิกเพื่อรับเงินคืนได้จนกว่าร้านจะส่งของ</ng-container>
            </p>
          }

          @for (group of item.optionGroups; track group.name; let groupIndex = $index) {
            <fieldset>
              <legend class="text-sm font-semibold text-ink-primary">{{ group.name }}</legend>
              <div class="mt-2 flex flex-wrap gap-2">
                @for (value of group.values; track value) {
                  <button
                    type="button"
                    class="flex items-center gap-2"
                    [attr.aria-pressed]="selection()[groupIndex] === value"
                    [class]="optionClass(groupIndex, value)"
                    (click)="select(groupIndex, value)"
                  >
                    @if (groupIndex === 0 && item.optionImageUrls[value]; as url) {
                      <img class="size-8 rounded-lg object-cover" alt="" [src]="url" />
                    }
                    {{ value }}
                  </button>
                }
              </div>
            </fieldset>
          }

          <div class="text-sm text-ink-muted">
            <p>
              <ng-container i18n>ขายโดย </ng-container>
              <a
                [routerLink]="['/shops', item.shop.id]"
                class="font-semibold text-ink-primary hover:underline"
                >{{ item.shop.name }}</a
              >
              @if (item.shop.mall) {
                <app-mall-badge class="ml-1" />
              }
            </p>
            <p>{{ shipping(item.shop) }}</p>
            <app-shop-holiday [holiday]="item.shop.holiday" />
            <a
              i18n
              [routerLink]="['/messages', item.shop.id]"
              [queryParams]="{ product: item.id }"
              class="my-1 inline-block font-semibold text-brand-primary hover:underline"
            >
              ถามร้านเกี่ยวกับสินค้านี้
            </a>
            @if (selectedVariant(); as variant) {
              <p>SKU: {{ variant.sku }}</p>
            }
          </div>

          @if (selectedVariant()) {
            <div class="space-y-3">
              <!-- One line from the start: the number arrives after the buttons below it -->
              <div class="h-5">
                @if (available() === 0) {
                  <p class="text-sm font-semibold text-danger">
                    @if (item.preorderShipsOn) {
                      <ng-container i18n>รับจองครบแล้ว</ng-container>
                    } @else {
                      <ng-container i18n>สินค้าหมด</ng-container>
                    }
                  </p>
                } @else if (available() !== undefined) {
                  <p class="text-sm text-ink-muted">
                    @if (item.preorderShipsOn) {
                      <ng-container i18n>รับจองอีก {{ available() }} ชิ้น</ng-container>
                    } @else {
                      <ng-container i18n>เหลือ {{ available() }} ชิ้น</ng-container>
                    }
                  </p>
                }
              </div>
              <div class="flex flex-wrap items-center gap-2">
                <input
                  #quantity
                  appOnly="digits"
                  type="number"
                  class="field-input w-20"
                  min="1"
                  max="99"
                  value="1"
                  aria-label="จำนวน"
                  i18n-aria-label
                />
                <app-shop-button
                  i18n
                  [disabled]="!orderable()"
                  (pressed)="addToCart(quantity.valueAsNumber)"
                >
                  เพิ่มลงตะกร้า
                </app-shop-button>
                <app-shop-button
                  i18n
                  variant="secondary"
                  [disabled]="!orderable()"
                  (pressed)="buyNow(quantity.valueAsNumber)"
                >
                  ซื้อเลย
                </app-shop-button>
              </div>
              @if (added()) {
                <p i18n class="text-sm font-medium text-brand-primary" role="status">
                  เพิ่มลงตะกร้าแล้ว
                  <a routerLink="/cart" class="ml-1 underline">ดูตะกร้า</a>
                </p>
              }
              @if (cartError()) {
                <p class="text-sm text-danger" role="alert">{{ cartError() }}</p>
              }
            </div>
          }
          <app-compare-button [slug]="item.slug" />
          <app-coupon-offers heading="คูปองของร้าน" i18n-heading [shopId]="item.shop.id" />
          <app-product-bundles [shopId]="item.shop.id" [productId]="item.id" />
        </div>

        <div class="md:col-span-2">
          <h2 i18n class="font-bold text-ink-primary">รายละเอียดสินค้า</h2>
          <p class="mt-2 text-sm whitespace-pre-line text-ink-muted">{{ item.description }}</p>
          <app-product-facts class="mt-5" [specs]="item.specs" [sizeChart]="item.sizeChart" />
          <app-report-content class="mt-3" [productId]="item.id" />
        </div>
      </article>
      <app-product-reviews class="panel mt-4" [productId]="item.id" (changed)="refreshRating()" />
      <app-product-questions class="panel mt-4" [productId]="item.id" />
      <app-recommendations class="mt-4" [productId]="item.id" />
      <app-recently-viewed class="mt-4" [except]="item.id" />
    } @else if (product.error()) {
      <div class="panel mt-3 text-center" role="alert">
        @if (notFound()) {
          <h1 i18n class="text-lg font-bold text-ink-primary">ไม่พบสินค้านี้</h1>
          <p i18n class="mt-1 text-sm text-ink-muted">สินค้าอาจถูกลบหรือปิดการขายแล้ว</p>
        } @else {
          <p i18n class="text-sm text-ink-muted">โหลดสินค้าไม่สำเร็จ</p>
          <div class="mt-3">
            <app-shop-button i18n variant="secondary" (pressed)="product.reload()">
              ลองใหม่
            </app-shop-button>
          </div>
        }
      </div>
    } @else {
      <app-skeleton class="mt-3" shape="product" />
    }
  `,
})
export class ProductDetailPageComponent {
  readonly date = formatDate;
  private readonly route = inject(ActivatedRoute);
  private readonly api = inject(ShopApi);
  private readonly auth = inject(AuthStore);
  private readonly router = inject(Router);
  protected readonly wishlist = inject(WishlistStore);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly slug = toSignal(
    this.route.paramMap.pipe(map((params) => params.get('slug') ?? '')),
    { initialValue: this.route.snapshot.paramMap.get('slug') ?? '' },
  );

  readonly product = httpResource<ProductDetail>(
    () => `/api/v1/products/${encodeURIComponent(this.slug())}`,
  );
  readonly notFound = computed(() => {
    const error = this.product.error();
    return error instanceof HttpErrorResponse && error.status === 404;
  });

  /** Of its own, so that a new review does not reload the product and lose the picked variant. */
  readonly rating = linkedSignal(() => ({
    average: this.product.hasValue() ? this.product.value().ratingAverage : null,
    count: this.product.hasValue() ? this.product.value().ratingCount : 0,
  }));

  /** Starts on the first variant and resets when another product loads. */
  readonly selection = linkedSignal<readonly string[]>(() =>
    this.product.hasValue() ? (this.product.value().variants[0]?.optionValues ?? []) : [],
  );
  readonly selectedVariant = computed(() => this.findVariant(this.selection()));

  /** The value of the first group that the customer picked. The page starts with the picture of the product. */
  private readonly pictured = linkedSignal(() => {
    this.product.value();
    return '';
  });
  readonly pictures = computed(() => {
    const product = this.product.value();
    return product
      ? [product.imageUrl, ...product.moreImageUrls].filter((url) => url !== null)
      : [];
  });
  /** Chosen below the big picture. Choosing an option value shows the picture of that value again. */
  readonly shownPicture = linkedSignal<string | null>(() => {
    this.product.value();
    this.pictured();
    return null;
  });
  /** Instead of the big picture, until the customer chooses a picture or an option value. */
  readonly showsVideo = linkedSignal(() => {
    this.shownPicture();
    this.product.value();
    this.pictured();
    return false;
  });
  readonly pictureUrl = computed(
    () =>
      this.shownPicture() ??
      this.product.value()?.optionImageUrls[this.pictured()] ??
      this.pictures()[0] ??
      null,
  );

  /** Stock changes all the time, so it is read in the browser and never becomes part of the SSR page. */
  private readonly stock = httpResource<readonly VariantAvailability[]>(() =>
    this.isBrowser && this.product.hasValue()
      ? {
          url: '/api/v1/inventory/availability',
          params: { variantIds: this.product.value().variants.map((variant) => variant.id) },
        }
      : undefined,
  );
  /** Undefined until stock is known. */
  readonly available = computed(() => {
    if (!this.stock.hasValue()) {
      return undefined;
    }
    const id = this.selectedVariant()?.id;
    return this.stock.value().find((item) => item.variantId === id)?.available ?? 0;
  });
  readonly adding = signal(false);
  readonly orderable = computed(
    () => !this.adding() && !!this.available() && !this.product.value()?.shop.holiday?.closed,
  );
  readonly added = signal(false);
  readonly cartError = signal('');

  readonly price = formatPrice;
  readonly shipping = formatShipping;
  readonly dateTime = formatDateTime;

  constructor() {
    const title = inject(Title);
    const meta = inject(PageMeta);
    const responseInit = inject(RESPONSE_INIT, { optional: true });
    const views = inject(ProductViewsService);
    const recentlyViewed = inject(RecentlyViewed);
    const shownId = computed(() => (this.product.hasValue() ? this.product.value().id : undefined));
    effect(() => {
      const id = shownId();
      if (id && this.isBrowser) {
        untracked(() => {
          void views.record(id);
          recentlyViewed.add(id);
        });
      }
    });
    effect(() => {
      if (this.product.hasValue()) {
        const { name, description, slug, imageUrl } = this.product.value();
        title.setTitle(`${name} — Apirat Shop`);
        meta.describe({
          title: name,
          description,
          path: `/products/${slug}`,
          imageUrl,
          type: 'product',
        });
      } else if (this.product.error() && responseInit) {
        // Tell crawlers the truth instead of a 200 page that says "not found"
        responseInit.status = this.notFound() ? 404 : 503;
      }
    });
  }

  async refreshRating(): Promise<void> {
    const { ratingAverage, ratingCount } = await this.api.getProduct(this.slug());
    this.rating.set({ average: ratingAverage, count: ratingCount });
  }

  async addToCart(quantity: number): Promise<void> {
    await this.order(quantity, async (variantId) => {
      await this.api.addToCart(variantId, quantity);
      this.added.set(true);
    });
  }

  /** Goes to the cart with only this item chosen, in exactly this quantity. The rest of the cart stays. */
  async buyNow(quantity: number): Promise<void> {
    await this.order(quantity, async (variantId) => {
      await this.api.addToCart(variantId, quantity);
      await this.api.setCartQuantity(variantId, quantity);
      await this.router.navigate(['/cart'], { queryParams: { only: variantId } });
    });
  }

  private async order(
    quantity: number,
    action: (variantId: string) => Promise<void>,
  ): Promise<void> {
    const variant = this.selectedVariant();
    if (!this.auth.initialized()) {
      await this.auth.ensureLoaded();
    }
    if (!this.auth.isAuthenticated()) {
      this.auth.loginWithKeycloak();
      return;
    }
    this.added.set(false);
    this.cartError.set('');
    if (!variant || !Number.isInteger(quantity) || quantity < 1 || quantity > 99) {
      this.cartError.set($localize`จำนวนต้องอยู่ระหว่าง 1–99 ชิ้น`);
      return;
    }
    this.adding.set(true);
    try {
      await action(variant.id);
    } catch (error) {
      this.cartError.set(problemMessage(error));
    } finally {
      this.adding.set(false);
    }
  }

  select(groupIndex: number, value: string): void {
    this.added.set(false);
    if (groupIndex === 0) {
      this.pictured.set(value);
      this.shownPicture.set(null);
    }
    this.selection.update((current) => replaceAt(current, groupIndex, value));
  }

  optionClass(groupIndex: number, value: string): string {
    const base = 'rounded-xl border px-3 py-1.5 text-sm ';
    if (this.selection()[groupIndex] === value) {
      return base + 'border-brand-primary font-semibold text-brand-primary';
    }
    return this.findVariant(replaceAt(this.selection(), groupIndex, value))
      ? base + 'border-border-subtle text-ink-primary hover:border-brand-primary'
      : base + 'border-dashed border-border-subtle text-ink-muted line-through';
  }

  private findVariant(optionValues: readonly string[]) {
    if (!this.product.hasValue()) {
      return undefined;
    }
    return this.product
      .value()
      .variants.find((variant) => variant.optionValues.every((v, i) => v === optionValues[i]));
  }
}

function replaceAt(values: readonly string[], index: number, value: string): readonly string[] {
  return values.map((current, i) => (i === index ? value : current));
}
