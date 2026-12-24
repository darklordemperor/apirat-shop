import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  Carrier,
  Cart,
  CartItem,
  CheckoutPreview,
  ChosenCarriers,
  Coupon,
  MAX_ADDRESSES,
  MemberQuota,
  SavedAddress,
} from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { formatDate } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { addressForm, THAI_POSTAL_CODE } from '../account/address-fields.component';
import { buyableIds, missingForFree, selectedMerchandise } from './cart-selection';
import { CartAddressComponent } from './cart-address.component';
import { CartCouponsComponent } from './cart-coupons.component';
import { CartItemComponent } from './cart-item.component';
import { CartPointsComponent } from './cart-points.component';
import { CartShippingComponent } from './cart-shipping.component';
import { CartTotalsComponent } from './cart-totals.component';
import { SavedItemsComponent } from './saved-items.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const EMPTY_CART: Cart = { shops: [] };
const MAX_REQUESTED_COUPONS = 5;

function asSet(ids: string | null): ReadonlySet<string> | null {
  return ids === null ? null : new Set(ids.split(','));
}

@Component({
  selector: 'app-cart-page',
  imports: [
    CartAddressComponent,
    CartCouponsComponent,
    CartItemComponent,
    CartPointsComponent,
    CartShippingComponent,
    CartTotalsComponent,
    MallBadgeComponent,
    ReactiveFormsModule,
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
      <div class="mt-4 grid items-start gap-4 lg:grid-cols-[1fr_22rem]">
        <app-skeleton shape="orders" [count]="2" />
        <app-skeleton class="panel" shape="lines" [count]="8" />
      </div>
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
      <div class="mt-4 grid items-start gap-4 lg:grid-cols-[1fr_22rem]">
        <div class="space-y-4">
          @for (shop of cart.value().shops; track shop.shopId) {
            <section class="panel" data-testid="cart-shop">
              <h2 class="font-bold">
                <a [routerLink]="['/shops', shop.shopId]" class="hover:underline">{{
                  shop.shopName
                }}</a>
                @if (shop.mall) {
                  <app-mall-badge class="ml-1" />
                }
              </h2>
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
              <!-- Always as high as it can get: it changes with every choice, and there are shops below -->
              <div class="mt-3 min-h-16 border-t border-border-subtle pt-2">
                @if (shopQuotes().get(shop.shopId); as shipping) {
                  <app-cart-shipping
                    [quote]="shipping"
                    [missing]="
                      shipping.shippingFee > 0 && !shipping.parcels?.apart
                        ? missingForFree(shop.freeShippingFrom, shipping.subtotal)
                        : null
                    "
                    (carrierChosen)="chooseCarrier(shop.shopId, $event)"
                    (apartChosen)="sendApart(shop.shopId, $event)"
                  />
                }
              </div>
            </section>
          }
        </div>

        @if (!besideReady()) {
          <app-skeleton class="panel" shape="lines" [count]="8" />
        }
        <div class="space-y-4" [class.hidden]="!besideReady()">
          <app-cart-coupons
            [quote]="quote()"
            [offers]="offers()"
            [quota]="quota.hasValue() ? quota.value() : undefined"
            [loading]="preview.isLoading()"
            [error]="preview.error()"
            [chosen]="couponCodes().length > 0"
            (applied)="applyCoupon($event)"
            (removed)="removeCoupon($event)"
            (cleared)="couponCodes.set([])"
            (retried)="preview.reload()"
          />

          <form class="panel space-y-3 text-sm" [formGroup]="address" (ngSubmit)="checkout()">
            <h2 i18n class="font-bold">ที่อยู่จัดส่ง</h2>
            <app-cart-address
              [form]="address"
              [saved]="savedAddresses()"
              [chosen]="chosenAddress()"
              [canSave]="canSaveAddress()"
              [(save)]="saveAddress"
              (idChosen)="chosenAddressId.set($event)"
            />
            @if (quote(); as current) {
              <app-cart-points [points]="current.points" [(use)]="usePoints" />
            }
            <app-cart-totals
              [quote]="quote()"
              [count]="selected().size"
              [merchandise]="merchandise()"
              [toBangkok]="!postalCode()"
            />
            @if (error()) {
              <p class="text-danger" role="alert">{{ error() }}</p>
            }
            <app-shop-button
              type="submit"
              [disabled]="busy() || selected().size === 0 || awaitingQuote()"
            >
              @if (busy()) {
                <ng-container i18n>กำลังดำเนินการ…</ng-container>
              } @else {
                <ng-container i18n>สั่งซื้อ</ng-container>
              }
            </app-shop-button>
          </form>
        </div>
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
  `,
})
export class CartPageComponent {
  private readonly api = inject(ShopApi);
  private readonly router = inject(Router);

  readonly date = formatDate;
  readonly cart = httpResource<Cart>(() => '/api/v1/cart');
  private readonly saved = httpResource<Cart>(() => '/api/v1/cart/saved');
  /** Undefined when nothing is saved for later. An error only hides the list. */
  readonly savedCart = computed(() => {
    const saved = this.saved.hasValue() ? this.saved.value() : EMPTY_CART;
    return saved.shops.length > 0 ? saved : undefined;
  });
  /** The items that the customer wants to buy right now; null for the whole cart. */
  private readonly only = asSet(inject(ActivatedRoute).snapshot.queryParamMap.get('only'));
  private readonly toggled = signal<ReadonlySet<string>>(new Set());
  private readonly currentCart = computed(() =>
    this.cart.hasValue() ? this.cart.value() : EMPTY_CART,
  );
  readonly selected = computed<ReadonlySet<string>>(
    () => new Set(buyableIds(this.currentCart(), this.toggled(), this.only)),
  );
  readonly merchandise = computed(() => selectedMerchandise(this.currentCart(), this.selected()));

  /** As the customer asked for them, latest first. Kept when one does not apply: it may again later. */
  readonly couponCodes = signal<readonly string[]>([]);
  readonly usePoints = signal(false);
  readonly preview = resource({
    params: () => {
      const variantIds = [...this.selected()];
      return variantIds.length > 0
        ? {
            variantIds,
            couponCodes: this.couponCodes(),
            usePoints: this.usePoints(),
            postalCode: this.postalCode(),
            carriers: this.carriers(),
            apart: this.apart(),
          }
        : undefined;
    },
    loader: ({ params }) => this.api.previewCheckout(params),
  });
  /** The latest answer, also while the next one is on its way, so the page does not jump. */
  readonly quote = linkedSignal<CheckoutPreview | undefined, CheckoutPreview | undefined>({
    source: () => (this.preview.hasValue() ? this.preview.value() : undefined),
    computation: (latest, previous) =>
      latest ?? (this.selected().size > 0 ? previous?.value : undefined),
  });
  readonly shopQuotes = computed(
    () => new Map(this.quote()?.shops.map((shop) => [shop.shopId, shop])),
  );
  readonly awaitingQuote = computed(
    () => this.preview.isLoading() || this.preview.error() !== undefined || !this.quote(),
  );
  private readonly shopIds = computed(() => this.currentCart().shops.map((shop) => shop.shopId), {
    equal: (a, b) => a.join() === b.join(),
  });
  private readonly usableCoupons = httpResource<Coupon[]>(() => {
    const shopIds = this.shopIds();
    return shopIds.length > 0 ? { url: '/api/v1/coupons', params: { shopIds } } : undefined;
  });
  /** Null without a membership. An error only hides the line. */
  readonly quota = httpResource<MemberQuota | null>(() => '/api/v1/coupons/quota');
  /** An error only hides the list; a code can still be typed. */
  readonly offers = computed(() =>
    this.usableCoupons.hasValue()
      ? this.usableCoupons.value().filter((coupon) => !this.couponCodes().includes(coupon.code))
      : [],
  );

  readonly busy = signal(false);
  readonly error = signal('');
  readonly missingForFree = missingForFree;
  readonly message = problemMessage;

  /** An error only hides the list; an address can still be typed. */
  private readonly addressBook = httpResource<readonly SavedAddress[]>(
    () => '/api/v1/users/me/addresses',
  );
  readonly savedAddresses = computed(() =>
    this.addressBook.hasValue() ? this.addressBook.value() : [],
  );
  /** Undefined until the customer chooses, '' for another address than the saved ones. */
  readonly chosenAddressId = signal<string | undefined>(undefined);
  readonly chosenAddress = computed(() => {
    const id = this.chosenAddressId();
    return this.savedAddresses().find((item) =>
      id === undefined ? item.isDefault : item.id === id,
    );
  });
  readonly address = addressForm();
  private readonly typedPostalCode = toSignal(this.address.controls.postalCode.valueChanges);
  /** Undefined until there is a whole one. */
  readonly postalCode = computed(() => {
    const chosen = this.chosenAddress();
    const code = chosen ? chosen.postalCode : this.typedPostalCode();
    return code && THAI_POSTAL_CODE.test(code) ? code : undefined;
  });
  private readonly carriers = signal<ChosenCarriers>({});
  /** Shops that send pre-orders later than the rest. */
  private readonly apart = signal<readonly string[]>([]);
  /** Coupons, addresses and prices show up together, once: each of them would move the ones below it. */
  readonly besideReady = linkedSignal<boolean, boolean>({
    source: () =>
      [this.quota, this.usableCoupons, this.addressBook].every(
        (part) => part.status() !== 'loading',
      ) &&
      (this.quote() !== undefined ||
        this.preview.error() !== undefined ||
        this.selected().size === 0),
    computation: (ready, previous) => ready || previous?.value === true,
  });
  readonly saveAddress = signal(true);
  readonly canSaveAddress = computed(
    () => this.addressBook.hasValue() && this.savedAddresses().length < MAX_ADDRESSES,
  );

  /** Kept while the same request is retried, so a lost response can never place two checkouts. */
  private attempt = { request: '', key: '' };

  toggle(variantId: string): void {
    this.toggled.update((current) => {
      const next = new Set(current);
      if (!next.delete(variantId)) {
        next.add(variantId);
      }
      return next;
    });
  }

  chooseCarrier(shopId: string, carrier: Carrier): void {
    this.carriers.update((carriers) => ({ ...carriers, [shopId]: carrier }));
  }

  sendApart(shopId: string, wanted: boolean): void {
    this.apart.update((shops) => [
      ...shops.filter((other) => other !== shopId),
      ...(wanted ? [shopId] : []),
    ]);
  }

  /** The latest coupon goes first, so it wins over an earlier one of the same type. */
  applyCoupon(input: string): void {
    const code = input.trim().toUpperCase();
    if (code) {
      this.couponCodes.update((codes) =>
        [code, ...codes.filter((other) => other !== code)].slice(0, MAX_REQUESTED_COUPONS),
      );
    }
  }

  removeCoupon(code: string): void {
    this.couponCodes.update((codes) => codes.filter((other) => other !== code));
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

  async checkout(): Promise<void> {
    const saved = this.chosenAddress();
    this.address.markAllAsTouched();
    if (!saved && this.address.invalid) {
      this.error.set($localize`กรุณากรอกที่อยู่จัดส่งและเบอร์โทรให้ถูกต้อง`);
      return;
    }
    const { recipientName, phone, address, postalCode } = saved ?? this.address.getRawValue();
    const quote = this.quote();
    if (!quote || !postalCode) {
      return; // The page says what is missing
    }
    const request = {
      variantIds: [...this.selected()],
      couponCodes: quote.appliedCoupons.map((coupon) => coupon.code),
      expectedTotal: quote.grandTotal,
      usePoints: this.usePoints(),
      recipientName,
      phone,
      address,
      postalCode,
      carriers: Object.fromEntries(quote.shops.map((shop) => [shop.shopId, shop.carrier])),
      apart: quote.shops.filter((shop) => shop.parcels?.apart).map((shop) => shop.shopId),
    };
    const serialized = JSON.stringify(request);
    if (this.attempt.request !== serialized) {
      this.attempt = { request: serialized, key: crypto.randomUUID() };
    }
    await this.run(async () => {
      const placed = await this.api.placeCheckout(request, this.attempt.key);
      if (!saved && this.saveAddress() && this.canSaveAddress()) {
        // The order is placed, so a failure here must not look like a failed order
        await this.api
          .saveAddress({ recipientName, phone, address, postalCode })
          .catch(() => undefined);
      }
      await this.router.navigate(['/checkout', placed.id]);
    });
    if (this.error()) {
      this.cart.reload(); // Show the price or stock that changed
      this.preview.reload();
      this.quota.reload();
    }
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
