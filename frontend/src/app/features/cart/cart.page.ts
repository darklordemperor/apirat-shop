import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Cart, CartItem, CartShop, PreviewRequest } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatDate } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { CartCouponsComponent } from './cart-coupons.component';
import { CartItemComponent } from './cart-item.component';
import { buyableIds, EMPTY_CART, isBuyable, selectedMerchandise } from './cart-selection';
import { checkoutQuote, idsOf, listOf } from './checkout-quote';
import { SavedItemsComponent } from './saved-items.component';

/** Chooses what to buy, and with which coupons. Everything else is asked by the page that confirms the order. */
@Component({
  selector: 'app-cart-page',
  imports: [
    CartCouponsComponent,
    CartItemComponent,
    MallBadgeComponent,
    RouterLink,
    SavedItemsComponent,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 i18n class="text-xl font-bold text-ink-primary">ตะกร้าสินค้า</h1>

    @if (cart.error()) {
      <div class="panel mt-4 text-sm" role="alert">
        <p class="mb-3 text-danger">{{ message(cart.error()) }}</p>
        <app-shop-button i18n variant="secondary" (pressed)="cart.reload()">ลองใหม่</app-shop-button>
      </div>
    } @else if (!cart.hasValue()) {
      <app-skeleton class="mt-4" shape="orders" [count]="3" />
    } @else if (cart.value().shops.length === 0) {
      <div class="panel mt-4 text-center text-sm text-ink-muted">
        <p i18n>ยังไม่มีสินค้าในตะกร้า</p>
        <a
          i18n
          routerLink="/"
          class="mt-2 inline-block font-semibold text-brand-primary hover:underline"
        >
          เลือกซื้อสินค้า →
        </a>
      </div>
    } @else {
      <div class="mt-4 space-y-4">
        @for (shop of cart.value().shops; track shop.shopId) {
          <section class="panel" data-testid="cart-shop">
            <div class="flex items-center gap-3">
              <input
                type="checkbox"
                class="accent-brand-primary"
                ariaLabel="เลือกทุกชิ้นของร้าน {{ shop.shopName }}"
                i18n-ariaLabel
                data-testid="select-shop"
                [checked]="shopSelection(shop) === 'all'"
                [indeterminate]="shopSelection(shop) === 'some'"
                [disabled]="buyableOf(shop).length === 0"
                (change)="toggleShop(shop)"
              />
              <h2 class="font-bold">
                <a [routerLink]="['/shops', shop.shopId]" class="hover:underline">{{
                  shop.shopName
                }}</a>
                @if (shop.mall) {
                  <app-mall-badge class="ml-1" />
                }
              </h2>
            </div>
            @if (shop.opensOn; as day) {
              <p i18n class="mt-1 text-sm font-semibold text-danger" data-testid="shop-closed">
                ร้านหยุดพัก เปิดอีกครั้ง {{ date(day) }} สินค้าจะรออยู่ในตะกร้า
              </p>
            }
            <ul>
              @for (item of shop.items; track item.variantId) {
                <li
                  class="mt-3 flex items-start gap-3 border-t border-border-subtle pt-3 text-sm"
                  data-testid="cart-item"
                >
                  <app-cart-item
                    [item]="item"
                    [selected]="selected().has(item.variantId)"
                    [busy]="busy()"
                    [closed]="shop.opensOn !== null"
                    (toggled)="toggle(item.variantId)"
                    (quantityChosen)="changeQuantity(item, $event)"
                    (removed)="remove(item)"
                    (savedForLater)="saveForLater(item)"
                  />
                </li>
              }
            </ul>
          </section>
        }
      </div>
    }
    @if (cart.hasValue() && savedCart(); as later) {
      @if (cart.value().shops.length === 0 && error()) {
        <p class="mt-4 text-sm text-danger" role="alert">{{ error() }}</p>
      }
      <app-saved-items
        class="mt-4 block"
        [saved]="later"
        [busy]="busy()"
        (putBack)="putBack($event)"
        (removed)="removeSaved($event)"
      />
    }
    @if (cart.hasValue() && cart.value().shops.length > 0) {
      <!-- Room for the bar below, so it never covers the end of the page -->
      <div class="h-32" aria-hidden="true"></div>
      <section
        class="fixed inset-x-0 bottom-[calc(3.6875rem+env(safe-area-inset-bottom))] z-20 border-t border-border-subtle bg-surface-card shadow-[0_-4px_16px_rgb(59_10_26/0.08)] md:bottom-0"
        aria-label="สรุปตะกร้า"
        i18n-aria-label
        data-testid="cart-bar"
      >
        <div class="mx-auto max-w-7xl px-4 py-2">
          @if (error()) {
            <p class="py-1 text-sm text-danger" role="alert">{{ error() }}</p>
          }
          <app-cart-coupons
            [request]="request()"
            [quote]="quote()"
            [loading]="preview.isLoading()"
            [error]="preview.error()"
            [(codes)]="couponCodes"
            (retried)="preview.reload()"
          />
          <div
            class="mt-1 flex items-center justify-between gap-3 border-t border-border-subtle pt-2"
          >
            <p class="min-w-0 text-xs text-ink-muted">
              <ng-container i18n>สินค้า {{ selected().size }} รายการ</ng-container>
              <span
                class="block text-lg leading-tight font-bold text-brand-primary"
                data-testid="cart-total"
                >{{ price(total()) }}</span
              >
              <ng-container i18n>ยังไม่รวมค่าจัดส่ง</ng-container>
            </p>
            <app-shop-button
              i18n
              [disabled]="busy() || selected().size === 0"
              (pressed)="confirm()"
            >
              ยืนยันคำสั่งซื้อ
            </app-shop-button>
          </div>
        </div>
      </section>
    }
  `,
})
export class CartPageComponent {
  private readonly api = inject(ShopApi);
  private readonly router = inject(Router);

  readonly date = formatDate;
  readonly price = formatPrice;
  readonly message = problemMessage;
  readonly cart = httpResource<Cart>(() => '/api/v1/cart');
  private readonly saved = httpResource<Cart>(() => '/api/v1/cart/saved');
  /** Undefined when nothing is saved for later. An error only hides the list. */
  readonly savedCart = computed(() => {
    const saved = this.saved.hasValue() ? this.saved.value() : EMPTY_CART;
    return saved.shops.length > 0 ? saved : undefined;
  });
  private readonly parameters = inject(ActivatedRoute).snapshot.queryParamMap;
  /** The items that the customer wants to buy right now; null for the whole cart. */
  private readonly only = idsOf(this.parameters.get('only'));
  private readonly toggled = signal<ReadonlySet<string>>(new Set());
  private readonly currentCart = computed(() =>
    this.cart.hasValue() ? this.cart.value() : EMPTY_CART,
  );
  readonly selected = computed<ReadonlySet<string>>(
    () => new Set(buyableIds(this.currentCart(), this.toggled(), this.only)),
  );

  readonly couponCodes = signal(listOf(this.parameters.get('coupons')));
  readonly request = computed<PreviewRequest | undefined>(() => {
    const variantIds = [...this.selected()];
    return variantIds.length > 0
      ? { variantIds, couponCodes: this.couponCodes(), usePoints: false, carriers: {}, apart: [] }
      : undefined;
  });
  private readonly checkoutQuote = checkoutQuote(this.request);
  readonly preview = this.checkoutQuote.preview;
  readonly quote = this.checkoutQuote.quote;
  /** Without the delivery: nobody knows yet where it goes. */
  readonly total = computed(() => {
    const quote = this.quote();
    return quote
      ? quote.merchandiseTotal - quote.productDiscount
      : selectedMerchandise(this.currentCart(), this.selected());
  });

  readonly busy = signal(false);
  readonly error = signal('');

  toggle(...variantIds: readonly string[]): void {
    this.toggled.update((current) => {
      const next = new Set(current);
      for (const id of variantIds) {
        if (!next.delete(id)) {
          next.add(id);
        }
      }
      return next;
    });
  }

  buyableOf(shop: CartShop): readonly string[] {
    return shop.opensOn === null ? shop.items.filter(isBuyable).map((item) => item.variantId) : [];
  }

  shopSelection(shop: CartShop): 'all' | 'some' | 'none' {
    const buyable = this.buyableOf(shop);
    const chosen = buyable.filter((id) => this.selected().has(id)).length;
    return chosen === 0 ? 'none' : chosen === buyable.length ? 'all' : 'some';
  }

  /** Selects all of a shop, or nothing when all of it was selected. */
  toggleShop(shop: CartShop): void {
    const wanted = this.shopSelection(shop) !== 'all';
    this.toggle(...this.buyableOf(shop).filter((id) => this.selected().has(id) !== wanted));
  }

  /** The addresses of the pages remember the choice, so going back or loading again keeps it. */
  async confirm(): Promise<void> {
    const items = [...this.selected()].join();
    const coupons = this.couponCodes().join() || undefined;
    await this.router.navigate(['/cart'], {
      queryParams: { only: items, coupons },
      replaceUrl: true,
    });
    await this.router.navigate(['/checkout'], { queryParams: { items, coupons } });
  }

  async changeQuantity(item: CartItem, quantity: number): Promise<void> {
    await this.run(() => this.api.setCartQuantity(item.variantId, quantity));
    this.cart.reload();
  }

  async remove(item: CartItem): Promise<void> {
    await this.run(() => this.api.removeFromCart(item.variantId));
    this.cart.reload();
  }

  async saveForLater(item: CartItem): Promise<void> {
    await this.move(() => this.api.saveForLater(item.variantId));
  }

  async putBack(item: CartItem): Promise<void> {
    await this.move(() => this.api.putBackIntoCart(item.variantId));
  }

  async removeSaved(item: CartItem): Promise<void> {
    await this.run(() => this.api.removeSaved(item.variantId));
    this.saved.reload();
  }

  private async move(action: () => Promise<unknown>): Promise<void> {
    await this.run(action);
    this.cart.reload();
    this.saved.reload();
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
