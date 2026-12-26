import { HttpErrorResponse, httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  linkedSignal,
  RESPONSE_INIT,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { Page, ProductCard, Shop, ShopFront } from '../../core/api/api.models';
import { FollowingStore } from '../../core/following.store';
import { PageMeta } from '../../core/page-meta';
import { formatShipping } from '../../shared/format-price';
import { FollowButtonComponent } from '../../shared/ui/follow-button.component';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ResponseTimeComponent } from '../../shared/ui/response-time.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { ShopHolidayComponent } from '../../shared/ui/shop-holiday.component';
import { CouponOffersComponent } from '../coupons/coupon-offers.component';
import { ProductGridComponent } from './product-grid.component';
import { ProductStripComponent } from './product-strip.component';
import { knownSort, pageNumber, PRODUCT_PAGE_SIZE, PRODUCT_SORT_OPTIONS } from './product-sort';
import { LOCALE } from '../../core/language';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-shop-page',
  imports: [
    CouponOffersComponent,
    FollowButtonComponent,
    MallBadgeComponent,
    ProductGridComponent,
    ProductStripComponent,
    ResponseTimeComponent,
    RouterLink,
    ShopButtonComponent,
    ShopHolidayComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a i18n routerLink="/" class="text-sm font-medium text-brand-primary hover:underline">
      ← กลับหน้าร้าน
    </a>

    @if (shop.hasValue() && !front.isLoading()) {
      @let current = shop.value();
      <section class="mt-3 space-y-6">
        <header class="panel">
          @if (arranged().coverUrl; as cover) {
            <img
              class="mb-4 aspect-3/1 w-full rounded-xl bg-surface-canvas object-cover"
              width="1500"
              height="500"
              alt=""
              data-testid="shop-cover"
              [src]="cover"
            />
          }
          <h1 class="text-xl font-bold text-ink-primary">
            {{ current.name }}
            @if (current.mall) {
              <app-mall-badge class="ml-1 align-middle" />
            }
          </h1>
          <p class="mt-2 text-sm whitespace-pre-line text-ink-muted">{{ current.description }}</p>
          <p class="mt-2 text-sm text-ink-muted">{{ shipping(current) }}</p>
          <app-shop-holiday [holiday]="current.holiday" />
          <div class="mt-3 flex flex-wrap items-center gap-4 text-sm">
            <app-follow-button [shop]="current" />
            <a
              i18n
              [routerLink]="['/messages', current.id]"
              class="font-semibold text-brand-primary hover:underline"
            >
              แชตกับร้าน
            </a>
            <span i18n class="text-ink-muted" data-testid="followers">
              ผู้ติดตาม {{ followers().toLocaleString(locale) }} คน
            </span>
            <app-response-time [shopId]="current.id" />
          </div>
          @if (following.error()) {
            <p class="mt-2 text-sm text-danger" role="alert">{{ following.error() }}</p>
          }
        </header>

        <app-coupon-offers heading="คูปองของร้าน" i18n-heading [shopId]="current.id" />

        @if (arranged().featured.length > 0 && !group() && page() === 0) {
          <section class="space-y-2" aria-labelledby="featured">
            <h2 i18n id="featured" class="font-bold text-ink-primary">สินค้าแนะนำของร้าน</h2>
            <app-product-strip data-testid="featured" [products]="arranged().featured" />
          </section>
        }

        <div class="flex items-center justify-between gap-2">
          <h2 i18n class="font-bold text-ink-primary">สินค้าของร้าน</h2>
          <select
            #sort
            aria-label="เรียงลำดับ"
            i18n-aria-label
            class="field-select w-44"
            (change)="navigate({ sort: sort.value, page: null })"
          >
            @for (option of sortOptions; track option.value) {
              <option [value]="option.value" [selected]="option.value === query().get('sort')">
                {{ option.label }}
              </option>
            }
          </select>
        </div>
        @if (arranged().groups.length > 0) {
          <nav
            aria-label="กลุ่มสินค้าของร้าน"
            i18n-aria-label
            class="-mx-4 flex gap-2 scroll-row px-4 text-sm sm:mx-0 sm:flex-wrap sm:px-0"
          >
            @for (choice of choices(); track choice.id) {
              <button
                type="button"
                class="shrink-0 rounded-full border px-3 py-1.5 font-medium"
                [class]="
                  choice.id === group()
                    ? 'border-brand-primary text-brand-primary'
                    : 'border-border-subtle bg-surface-card text-ink-muted hover:text-ink-primary'
                "
                [attr.aria-pressed]="choice.id === group()"
                (click)="navigate({ group: choice.id, page: null })"
              >
                {{ choice.label }}
              </button>
            }
          </nav>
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
        } @else if (products.hasValue()) {
          <app-product-grid
            emptyText="ร้านนี้ยังไม่มีสินค้า"
            i18n-emptyText
            [products]="products.value()"
            [page]="page()"
            [showShop]="false"
            (pageChange)="navigate({ page: $event || null })"
          />
        } @else {
          <app-skeleton shape="products" [count]="10" />
        }
      </section>
    } @else if (shop.error()) {
      <div class="panel mt-3 text-center" role="alert">
        @if (notFound()) {
          <h1 i18n class="text-lg font-bold text-ink-primary">ไม่พบร้านค้านี้</h1>
          <p i18n class="mt-1 text-sm text-ink-muted">ร้านอาจปิดให้บริการแล้ว</p>
        } @else {
          <p i18n class="text-sm text-ink-muted">โหลดข้อมูลร้านไม่สำเร็จ</p>
          <div class="mt-3">
            <app-shop-button i18n variant="secondary" (pressed)="shop.reload()"
              >ลองใหม่</app-shop-button
            >
          </div>
        }
      </div>
    } @else {
      <app-skeleton class="panel mt-3" shape="lines" [count]="4" />
      <app-skeleton class="mt-6" shape="products" [count]="10" />
    }
  `,
})
export class ShopPageComponent {
  readonly locale = LOCALE;
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly shopId = toSignal(
    this.route.paramMap.pipe(map((params) => params.get('id') ?? '')),
    { initialValue: this.route.snapshot.paramMap.get('id') ?? '' },
  );

  readonly sortOptions = PRODUCT_SORT_OPTIONS;
  readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });
  readonly page = computed(() => pageNumber(this.query().get('page')));
  readonly shipping = formatShipping;

  readonly shop = httpResource<Shop>(() => `/api/v1/shops/${encodeURIComponent(this.shopId())}`);
  /** Without it the page still shows everything on sale. */
  readonly front = httpResource<ShopFront>(() =>
    this.shop.hasValue() ? `/api/v1/shops/${this.shop.value().id}/front` : undefined,
  );
  readonly arranged = computed<ShopFront>(() =>
    this.front.hasValue() ? this.front.value() : { coverUrl: null, featured: [], groups: [] },
  );
  /** Null for all products, also when the group in the address is gone. */
  readonly group = computed(
    () => this.arranged().groups.find(({ id }) => id === this.query().get('group'))?.id ?? null,
  );
  readonly choices = computed(() => [
    { id: null, label: $localize`ทั้งหมด` },
    ...this.arranged().groups.map(({ id, name, products }) => ({
      id,
      label: `${name} (${products.toLocaleString(LOCALE)})`,
    })),
  ]);
  /** 400 is an address that is not a shop id at all. */
  readonly notFound = computed(() => {
    const error = this.shop.error();
    return error instanceof HttpErrorResponse && (error.status === 404 || error.status === 400);
  });
  protected readonly following = inject(FollowingStore);
  /** Whether the customer followed the shop when it was counted. Undefined until both are known. */
  private readonly countedAsFollower = linkedSignal<boolean | undefined, boolean | undefined>({
    source: () =>
      this.shop.hasValue() && this.following.shops()
        ? this.following.follows(this.shop.value().id)
        : undefined,
    computation: (follows, previous) => previous?.value ?? follows,
  });
  readonly followers = computed(() => {
    if (!this.shop.hasValue()) {
      return 0;
    }
    const { id, followers } = this.shop.value();
    const counted = this.countedAsFollower();
    return counted === undefined
      ? followers
      : followers + Number(this.following.follows(id)) - Number(counted);
  });
  readonly products = httpResource<Page<ProductCard>>(() => {
    if (!this.shop.hasValue() || this.front.isLoading()) {
      return undefined;
    }
    const group = this.group();
    const sort = knownSort(this.query().get('sort'));
    return {
      url: '/api/v1/products',
      params: {
        shopId: this.shop.value().id,
        page: this.page(),
        size: PRODUCT_PAGE_SIZE,
        ...(sort ? { sort } : {}),
        ...(group ? { group } : {}),
      },
    };
  });

  constructor() {
    const title = inject(Title);
    const meta = inject(PageMeta);
    const responseInit = inject(RESPONSE_INIT, { optional: true });
    effect(() => {
      if (this.shop.hasValue()) {
        const { id, name, description } = this.shop.value();
        title.setTitle(`${name} — Apirat Shop`);
        meta.describe({ title: name, description, path: `/shops/${id}` });
      } else if (this.shop.error() && responseInit) {
        responseInit.status = this.notFound() ? 404 : 503;
      }
    });
  }

  navigate(queryParams: Record<string, string | number | null>): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams,
      queryParamsHandling: 'merge',
    });
  }
}
