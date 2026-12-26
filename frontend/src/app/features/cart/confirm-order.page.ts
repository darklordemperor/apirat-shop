import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  Carrier,
  Cart,
  ChosenCarriers,
  Gift,
  MAX_ADDRESSES,
  PreviewRequest,
  SavedAddress,
} from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPrice } from '../../shared/format-price';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { addressForm, THAI_POSTAL_CODE } from '../account/address-fields.component';
import { CartAddressComponent } from './cart-address.component';
import { CartCouponsComponent } from './cart-coupons.component';
import { CartGiftComponent } from './cart-gift.component';
import { CartPointsComponent } from './cart-points.component';
import { buyableIds, EMPTY_CART, missingForFree, selectedMerchandise } from './cart-selection';
import { CartShippingComponent } from './cart-shipping.component';
import { CartTotalsComponent } from './cart-totals.component';
import { checkoutQuote, idsOf, listOf } from './checkout-quote';
import { PaymentOptionsComponent } from './payment-options.component';

const NOTHING: ReadonlySet<string> = new Set();

/** The last look at an order: what is sent where and how, what it costs, and how it is paid. */
@Component({
  selector: 'app-confirm-order-page',
  imports: [
    CartAddressComponent,
    CartCouponsComponent,
    CartGiftComponent,
    CartPointsComponent,
    CartShippingComponent,
    CartTotalsComponent,
    PaymentOptionsComponent,
    ProductImageComponent,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a
      i18n
      routerLink="/cart"
      [queryParams]="backToCart()"
      class="text-sm font-medium text-brand-primary hover:underline"
      >← แก้ไขตะกร้า</a
    >
    <h1 i18n class="mt-1 text-xl font-bold text-ink-primary">ยืนยันคำสั่งซื้อ</h1>

    @if (cart.error()) {
      <div class="panel mt-4 text-sm" role="alert">
        <p class="mb-3 text-danger">{{ message(cart.error()) }}</p>
        <app-shop-button i18n variant="secondary" (pressed)="cart.reload()">ลองใหม่</app-shop-button>
      </div>
    } @else if (cart.hasValue() && selected().size === 0) {
      <div class="panel mt-4 text-center text-sm text-ink-muted">
        <p i18n>ไม่มีสินค้าที่เลือกไว้ หรือซื้อไม่ได้แล้ว</p>
        <a
          i18n
          routerLink="/cart"
          class="mt-2 inline-block font-semibold text-brand-primary hover:underline"
          >เลือกจากตะกร้า →</a
        >
      </div>
    } @else if (!ready()) {
      <div class="mt-4 grid items-start gap-4 lg:grid-cols-[1fr_22rem]">
        <app-skeleton shape="orders" [count]="3" />
        <app-skeleton class="panel" shape="lines" [count]="8" />
      </div>
    }
    <div
      class="mt-4 grid items-start gap-4 text-sm lg:grid-cols-[1fr_22rem]"
      [class.hidden]="!ready() || selected().size === 0"
    >
      <div class="min-w-0 space-y-4">
        <section class="panel" aria-labelledby="confirm-products">
          <h2 i18n id="confirm-products" class="font-bold">สินค้า</h2>
          @if (unavailable()) {
            <p i18n class="mt-1 text-danger" role="alert">
              สินค้าบางรายการที่เลือกไว้ซื้อไม่ได้แล้ว จึงไม่อยู่ในคำสั่งซื้อนี้
            </p>
          }
          @for (shop of shops(); track shop.shopId) {
            <div class="mt-3 border-t border-border-subtle pt-3" data-testid="confirm-shop">
              <h3 class="font-semibold">{{ shop.shopName }}</h3>
              <ul>
                @for (item of shop.items; track item.variantId) {
                  <li class="mt-2 flex items-start gap-3" data-testid="confirm-item">
                    <app-product-image
                      class="w-14 shrink-0 text-xl"
                      [name]="item.productName"
                      [url]="item.imageUrl"
                      [lazy]="true"
                    />
                    <div class="min-w-0 flex-1">
                      <p class="font-medium">{{ item.productName }}</p>
                      <p class="text-xs text-ink-muted">
                        @if (item.optionLabel) {
                          {{ item.optionLabel }} ·
                        }
                        {{ price(item.unitPrice) }} × {{ item.quantity }}
                      </p>
                    </div>
                    <p class="font-semibold">{{ price(item.lineTotal) }}</p>
                  </li>
                }
              </ul>
            </div>
          }
        </section>

        <section class="panel" aria-labelledby="confirm-delivery">
          <h2 i18n id="confirm-delivery" class="mb-3 font-bold">การจัดส่ง</h2>
          <app-cart-address
            [form]="address"
            [saved]="savedAddresses()"
            [chosen]="chosenAddress()"
            [canSave]="canSaveAddress()"
            [(save)]="saveAddress"
            (idChosen)="chosenAddressId.set($event)"
          />
          @for (shop of shops(); track shop.shopId) {
            <!-- Always as high as it can get: it changes with every choice, and there is more below -->
            <div
              class="mt-3 min-h-20 border-t border-border-subtle pt-3"
              data-testid="confirm-shipping"
            >
              <h3 class="font-semibold">{{ shop.shopName }}</h3>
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
          }
          <app-cart-gift class="mt-3 border-t border-border-subtle pt-3" [(gift)]="gift" />
        </section>
      </div>

      <div class="min-w-0 space-y-4">
        <section class="panel space-y-3" aria-label="คูปองและแต้ม" i18n-aria-label>
          <app-cart-coupons
            [request]="request()"
            [quote]="quote()"
            [loading]="preview.isLoading()"
            [error]="preview.error()"
            [(codes)]="couponCodes"
            (retried)="preview.reload()"
          />
          @if (quote(); as current) {
            <app-cart-points [points]="current.points" [(use)]="usePoints" />
          }
        </section>

        <section class="panel" aria-labelledby="confirm-payment">
          <h2 i18n id="confirm-payment" class="mb-3 font-bold">วิธีชำระเงิน</h2>
          <app-payment-options
            [amount]="quote()?.grandTotal"
            [cashRefusal]="gift() ? 'GIFT' : quote()?.cashRefusal"
          />
        </section>

        <section class="panel space-y-3" aria-labelledby="confirm-total">
          <h2 i18n id="confirm-total" class="font-bold">สรุปยอด</h2>
          <app-cart-totals
            [quote]="quote()"
            [count]="selected().size"
            [merchandise]="merchandise()"
            [toBangkok]="!postalCode()"
          />
          @if (error() || preview.error()) {
            <div role="alert">
              <p class="text-danger">{{ error() || message(preview.error()) }}</p>
              @if (!error()) {
                <button
                  i18n
                  type="button"
                  class="font-medium text-brand-primary hover:underline"
                  (click)="preview.reload()"
                >
                  ลองใหม่
                </button>
              }
            </div>
          }
          <app-shop-button
            class="block [&>button]:w-full"
            [disabled]="busy() || selected().size === 0 || awaitingQuote()"
            (pressed)="placeOrder()"
          >
            @if (busy()) {
              <ng-container i18n>กำลังดำเนินการ…</ng-container>
            } @else {
              <ng-container i18n>ยืนยันสั่งซื้อ</ng-container>
            }
          </app-shop-button>
        </section>
      </div>
    </div>
  `,
})
export class ConfirmOrderPageComponent {
  private readonly api = inject(ShopApi);
  private readonly router = inject(Router);
  private readonly parameters = inject(ActivatedRoute).snapshot.queryParamMap;

  readonly cart = httpResource<Cart>(() => '/api/v1/cart');
  private readonly currentCart = computed(() =>
    this.cart.hasValue() ? this.cart.value() : EMPTY_CART,
  );
  /** Chosen in the cart. */
  private readonly wanted = idsOf(this.parameters.get('items')) ?? NOTHING;
  readonly selected = computed<ReadonlySet<string>>(
    () => new Set(buyableIds(this.currentCart(), NOTHING, this.wanted)),
  );
  readonly unavailable = computed(
    () => this.cart.hasValue() && this.selected().size < this.wanted.size,
  );
  readonly shops = computed(() =>
    this.currentCart()
      .shops.map((shop) => ({
        ...shop,
        items: shop.items.filter((item) => this.selected().has(item.variantId)),
      }))
      .filter((shop) => shop.items.length > 0),
  );
  readonly merchandise = computed(() => selectedMerchandise(this.currentCart(), this.selected()));

  readonly couponCodes = signal(listOf(this.parameters.get('coupons')));
  readonly usePoints = signal(false);
  readonly gift = signal<Gift | null>(null);
  readonly backToCart = computed(() => ({
    only: [...this.wanted].join() || undefined,
    coupons: this.couponCodes().join() || undefined,
  }));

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
  readonly saveAddress = signal(true);
  readonly canSaveAddress = computed(
    () => this.addressBook.hasValue() && this.savedAddresses().length < MAX_ADDRESSES,
  );
  private readonly carriers = signal<ChosenCarriers>({});
  /** Shops that send pre-orders later than the rest. */
  private readonly apart = signal<readonly string[]>([]);

  readonly request = computed<PreviewRequest | undefined>(() => {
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
  });
  private readonly checkoutQuote = checkoutQuote(this.request);
  readonly preview = this.checkoutQuote.preview;
  readonly quote = this.checkoutQuote.quote;
  readonly awaitingQuote = this.checkoutQuote.awaiting;
  readonly shopQuotes = computed(
    () => new Map(this.quote()?.shops.map((shop) => [shop.shopId, shop])),
  );
  /** Everything shows up together, once: each part would move the ones below it. */
  readonly ready = linkedSignal<boolean, boolean>({
    source: () =>
      this.cart.hasValue() &&
      this.addressBook.status() !== 'loading' &&
      (this.quote() !== undefined || this.preview.error() !== undefined),
    computation: (ready, previous) => ready || previous?.value === true,
  });

  private readonly payment = viewChild.required(PaymentOptionsComponent);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly missingForFree = missingForFree;
  readonly message = problemMessage;
  readonly price = formatPrice;

  /** Kept while the same request is retried, so a lost response can never place two checkouts. */
  private attempt = { request: '', key: '' };

  chooseCarrier(shopId: string, carrier: Carrier): void {
    this.carriers.update((carriers) => ({ ...carriers, [shopId]: carrier }));
  }

  sendApart(shopId: string, wanted: boolean): void {
    this.apart.update((shops) => [
      ...shops.filter((other) => other !== shopId),
      ...(wanted ? [shopId] : []),
    ]);
  }

  async placeOrder(): Promise<void> {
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
    const payWith = this.payment().choice();
    const request = {
      variantIds: [...this.selected()],
      couponCodes: quote.appliedCoupons.map((coupon) => coupon.code),
      expectedTotal: quote.grandTotal,
      usePoints: this.usePoints(),
      gift: this.gift(),
      cashOnDelivery: payWith === 'CASH',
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
    this.busy.set(true);
    this.error.set('');
    try {
      const placed = await this.api.placeCheckout(request, this.attempt.key);
      if (!saved && this.saveAddress() && this.canSaveAddress()) {
        // The order is placed, so a failure here must not look like a failed order
        await this.api
          .saveAddress({ recipientName, phone, address, postalCode })
          .catch(() => undefined);
      }
      // Not in the address of the page: a link must never be able to pay
      await this.router.navigate(['/checkout', placed.id], {
        state: { payWith: payWith === 'CASH' ? undefined : payWith },
        replaceUrl: true,
      });
    } catch (error) {
      this.error.set(problemMessage(error));
      this.cart.reload(); // Show the price or stock that changed
      this.preview.reload();
    } finally {
      this.busy.set(false);
    }
  }
}
