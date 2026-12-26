import { HttpErrorResponse, httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  signal,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { ManagedProduct, Page, ProductStockTotal, Shop } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { AuthStore } from '../../core/auth/auth.store';
import { formatDateTime } from '../../shared/format-date-time';
import { formatPriceRange, formatShipping } from '../../shared/format-price';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { TwoStepHintComponent } from '../account/two-step-hint.component';
import { LowStockComponent } from './low-stock.component';
import { MallApplicationComponent } from './mall-application.component';
import { permissionLabels } from './shop-permissions';
import { SalesSummaryComponent } from './sales-summary.component';
import { LOCALE } from '../../core/language';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-seller-dashboard-page',
  imports: [
    LowStockComponent,
    MallApplicationComponent,
    ProductImageComponent,
    RouterLink,
    SalesSummaryComponent,
    ShopButtonComponent,
    SkeletonComponent,
    TwoStepHintComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-5">
      <div class="flex items-center justify-between">
        <h1 class="text-xl font-bold text-ink-primary">Seller Center</h1>
        @if (auth.can('ORDERS')) {
          <a
            i18n
            routerLink="/seller/orders"
            class="text-sm font-semibold text-brand-primary hover:underline"
          >
            คำสั่งซื้อของร้าน →
          </a>
        }
      </div>

      <app-two-step-hint />

      @if (!hintKnown()) {
        <app-skeleton class="panel" shape="lines" [count]="2" />
      } @else if (hasNoShop()) {
        <div class="panel text-sm">
          <p i18n>บัญชีนี้ยังไม่มีร้านค้า หรือร้านที่เพิ่งอนุมัติกำลังถูกสร้าง</p>
          <a
            i18n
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
          <p class="text-sm">
            {{ shipping(shop.value()) }}
            @if (auth.isSeller()) {
              <a
                i18n
                routerLink="/seller/shipping"
                class="ml-2 font-semibold text-brand-primary hover:underline"
              >
                ตั้งค่าการจัดส่ง →
              </a>
            }
          </p>
        </div>
        @if (auth.staffOf(); as membership) {
          <p i18n class="panel text-sm">
            คุณเป็นพนักงานของร้านนี้ · {{ labels(membership.permissions) }}
            <a
              routerLink="/staff-invitations"
              class="ml-2 font-semibold text-brand-primary hover:underline"
              >จัดการ →</a
            >
          </p>
        }
        @if (auth.can('REPORTS')) {
          <app-sales-summary />
        }
        @if (auth.can('PRODUCTS')) {
          <app-low-stock [class.hidden]="!panelsKnown()" />
        }
        @if (auth.isSeller()) {
          <app-mall-application [class.hidden]="!panelsKnown()" />
        }
      }

      @if (notice()) {
        <p class="text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }

      @if (auth.can('PRODUCTS') && panelsKnown()) {
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h2 i18n class="font-bold">สินค้าของฉัน</h2>
          @if (shop.hasValue()) {
            <div class="flex flex-wrap items-center gap-4">
              <a
                i18n
                routerLink="/seller/products/table"
                class="text-sm font-semibold text-brand-primary hover:underline"
              >
                แก้ราคาและสต็อกในตาราง
              </a>
              <a
                i18n
                routerLink="/seller/products/csv"
                class="text-sm font-semibold text-brand-primary hover:underline"
              >
                หลายรายการด้วยไฟล์
              </a>
              <a
                i18n
                routerLink="/seller/products/new"
                class="rounded-xl bg-brand-fill px-4 py-2 text-sm font-semibold text-white"
              >
                + เพิ่มสินค้า
              </a>
            </div>
          }
        </div>

        <form
          role="search"
          class="flex gap-2"
          (submit)="$event.preventDefault(); search(text.value)"
        >
          <input
            #text
            type="search"
            name="q"
            class="field-input min-w-0 flex-1"
            aria-label="ค้นหาสินค้าของร้าน"
            i18n-aria-label
            placeholder="ค้นหาชื่อสินค้า"
            i18n-placeholder
          />
          <app-shop-button i18n type="submit" variant="secondary">ค้นหา</app-shop-button>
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
                    <ng-container i18n
                      >{{ priceRange(item) }} · {{ item.variantCount }} ตัวเลือก
                    </ng-container>
                    @if (stockOf(item); as stock) {
                      ·
                      <span [class]="stock.empty ? 'font-semibold text-danger' : ''">{{
                        stock.text
                      }}</span>
                    }
                    @if (item.onSale) {
                      <ng-container i18n>· กำลังลดราคา</ng-container>
                    }
                    @if (item.publishAt; as time) {
                      <span i18n class="font-semibold text-brand-primary"
                        >· เริ่มขาย {{ dateTime(time) }}</span
                      >
                    } @else if (item.draft) {
                      <span i18n class="font-semibold text-ink-primary">· ร่าง ยังไม่เปิดขาย</span>
                    } @else if (item.hidden) {
                      <span i18n class="font-semibold text-ink-primary">· ซ่อนอยู่</span>
                    }
                    @if (item.blocked) {
                      <span i18n class="font-semibold text-danger">· ถูกผู้ดูแลระบบระงับ</span>
                    }
                  </p>
                </div>
                <div class="flex flex-wrap items-center gap-4 text-sm font-medium">
                  <a
                    i18n
                    [routerLink]="['/seller/products', item.id, 'stock']"
                    class="text-brand-primary hover:underline"
                  >
                    สต็อก
                  </a>
                  <a
                    i18n
                    [routerLink]="['/seller/products', item.id]"
                    class="text-brand-primary hover:underline"
                  >
                    แก้ไข
                  </a>
                  <button
                    type="button"
                    class="text-brand-primary hover:underline"
                    [attr.aria-label]="hideLabel(item)"
                    (click)="setHidden(item, !item.hidden)"
                  >
                    @if (item.draft || item.publishAt) {
                      <ng-container i18n>เปิดขายเลย</ng-container>
                    } @else if (item.hidden) {
                      <ng-container i18n>แสดง</ng-container>
                    } @else {
                      <ng-container i18n>ซ่อน</ng-container>
                    }
                  </button>
                  <button
                    i18n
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
                @if (query()) {
                  <ng-container i18n>ไม่พบสินค้าที่ค้นหา</ng-container>
                } @else {
                  <ng-container i18n>ยังไม่มีสินค้า</ng-container>
                }
              </li>
            }
          </ul>
          @if (products.value().totalPages > 1) {
            <div class="flex items-center justify-center gap-3 text-sm">
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="page() === 0"
                (pressed)="page.set(page() - 1)"
              >
                ก่อนหน้า
              </app-shop-button>
              <span>{{ page() + 1 }} / {{ products.value().totalPages }}</span>
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="page() + 1 >= products.value().totalPages"
                (pressed)="page.set(page() + 1)"
              >
                ถัดไป
              </app-shop-button>
            </div>
          }
        } @else {
          <app-skeleton shape="rows" [count]="6" />
        }
      }
    </section>
  `,
})
export class SellerDashboardPageComponent {
  private readonly api = inject(SellerApi);
  readonly auth = inject(AuthStore);

  readonly page = signal(0);
  readonly query = signal('');
  readonly shop = httpResource<Shop>(() => '/api/v1/seller/shop');
  readonly products = httpResource<Page<ManagedProduct>>(() =>
    this.auth.can('PRODUCTS')
      ? { url: '/api/v1/seller/products', params: { q: this.query(), page: this.page() } }
      : undefined,
  );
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
  private readonly hint = viewChild(TwoStepHintComponent);
  /** The rest waits for the first answer of the hint above it, like the products do for the panels. */
  readonly hintKnown = linkedSignal<boolean, boolean>({
    source: () => this.hint()?.authenticators.isLoading() === false,
    computation: (known, previous) => known || previous?.value === true,
  });
  private readonly sales = viewChild(SalesSummaryComponent);
  private readonly lowStock = viewChild(LowStockComponent);
  private readonly mall = viewChild(MallApplicationComponent);
  /** The rest shows up together once every panel has its first answer: each would push down what is below it. */
  readonly panelsKnown = linkedSignal<boolean, boolean>({
    source: () =>
      this.hintKnown() &&
      this.shop.status() !== 'loading' &&
      (!this.shop.hasValue() ||
        ((!this.auth.can('REPORTS') || this.sales()?.summary.isLoading() === false) &&
          this.lowStock()?.known() === true &&
          (!this.auth.isSeller() || this.mall()?.application.isLoading() === false))),
    computation: (known, previous) => known || previous?.value === true,
  });
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;
  readonly labels = permissionLabels;
  readonly shipping = formatShipping;
  readonly dateTime = formatDateTime;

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
      ? { text: $localize`เหลือ ${units.toLocaleString(LOCALE)} ชิ้น`, empty: false }
      : { text: $localize`สินค้าหมด`, empty: true };
  }

  search(text: string): void {
    this.query.set(text.trim());
    this.page.set(0);
  }

  hideLabel({ hidden, draft, publishAt, name }: ManagedProduct): string {
    if (draft || publishAt) {
      return $localize`เปิดขาย ${name} เลย`;
    }
    return hidden ? $localize`แสดง ${name}` : $localize`ซ่อน ${name}`;
  }

  async setHidden(item: ManagedProduct, hidden: boolean): Promise<void> {
    const notice = hidden ? $localize`ซ่อนสินค้าแล้ว ลูกค้าจะไม่เห็นและซื้อไม่ได้` : $localize`แสดงสินค้าแล้ว`;
    await this.run(notice, async () => {
      await this.api.setProductHidden(item.id, hidden);
      this.products.reload();
    });
  }

  async remove(item: ManagedProduct): Promise<void> {
    if (!confirm($localize`ลบสินค้า "${item.name}" ใช่หรือไม่?`)) {
      return;
    }
    await this.run($localize`ลบสินค้าแล้ว`, async () => {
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
