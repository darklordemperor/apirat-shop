import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  Cart,
  CartItem,
  Coupon,
  MAX_ADDRESSES,
  MemberQuota,
  SavedAddress,
} from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPrice } from '../../shared/format-price';
import { formatPhone } from '../../shared/phone-number';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { RegularPriceComponent } from '../../shared/ui/regular-price.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { AddressFieldsComponent, addressForm } from '../account/address-fields.component';
import { COUPON_REJECTION_LABELS, describeCoupon } from '../coupons/coupon-text';
import { TIER_NAMES } from '../membership/membership-text';
import { buyableIds, isBuyable, selectedTotals, shopShipping } from './cart-selection';

const EMPTY_CART: Cart = { shops: [] };
const MAX_REQUESTED_COUPONS = 5;

function asSet(ids: string | null): ReadonlySet<string> | null {
  return ids === null ? null : new Set(ids.split(','));
}

@Component({
  selector: 'app-cart-page',
  imports: [
    AddressFieldsComponent,
    MallBadgeComponent,
    OnlyCharactersDirective,
    ProductImageComponent,
    ReactiveFormsModule,
    RegularPriceComponent,
    RouterLink,
    ShopButtonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-xl font-bold text-ink-primary">ตะกร้าสินค้า</h1>

    @if (cart.error()) {
      <div class="panel mt-4 text-sm" role="alert">
        <p class="mb-3 text-danger">{{ message(cart.error()) }}</p>
        <app-shop-button variant="secondary" (pressed)="cart.reload()">ลองใหม่</app-shop-button>
      </div>
    } @else if (!cart.hasValue()) {
      <p class="mt-4 text-sm text-ink-muted" role="status">กำลังโหลด…</p>
    } @else if (cart.value().shops.length === 0) {
      <div class="panel mt-4 text-center text-sm text-ink-muted">
        <p>ยังไม่มีสินค้าในตะกร้า</p>
        <a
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
              @let delivery = shipping(shop, selected());
              <p class="text-xs text-ink-muted" data-testid="cart-shipping">
                @if (delivery.missing !== null) {
                  ค่าจัดส่ง {{ price(delivery.fee) }} ·
                  <span class="font-medium text-brand-primary"
                    >ซื้อเพิ่มอีก {{ price(delivery.missing) }} ส่งฟรี</span
                  >
                } @else if (delivery.fee === 0) {
                  ส่งฟรี
                } @else {
                  ค่าจัดส่ง {{ price(delivery.fee) }}
                }
              </p>
              <ul>
                @for (item of shop.items; track item.variantId) {
                  <li
                    class="mt-3 flex items-start gap-3 border-t border-border-subtle pt-3 text-sm"
                    data-testid="cart-item"
                  >
                    <input
                      type="checkbox"
                      class="mt-1 accent-brand-primary"
                      [attr.aria-label]="'เลือก ' + item.productName"
                      [checked]="selected().has(item.variantId)"
                      [disabled]="!buyable(item)"
                      (change)="toggle(item.variantId)"
                    />
                    <app-product-image
                      class="w-16 shrink-0 text-2xl"
                      [name]="item.productName"
                      [url]="item.imageUrl"
                      [lazy]="true"
                    />
                    <div class="min-w-0 flex-1">
                      <a
                        [routerLink]="['/products', item.productSlug]"
                        class="font-semibold hover:underline"
                      >
                        {{ item.productName }}
                      </a>
                      @if (item.optionLabel) {
                        <p class="text-xs text-ink-muted">{{ item.optionLabel }}</p>
                      }
                      <p class="text-xs text-ink-muted">
                        {{ price(item.unitPrice) }} / ชิ้น
                        @if (item.regularPrice; as regular) {
                          <app-regular-price [amount]="regular" />
                        }
                      </p>
                      @if (!item.sellable) {
                        <p class="text-xs font-semibold text-danger">สินค้านี้หยุดขายแล้ว</p>
                      } @else if (item.available === 0) {
                        <p class="text-xs font-semibold text-danger">สินค้าหมด</p>
                      } @else if (item.available < item.quantity) {
                        <p class="text-xs font-semibold text-danger">
                          เหลือ {{ item.available }} ชิ้น กรุณาลดจำนวน
                        </p>
                      }
                      <div class="mt-2 flex items-center gap-3">
                        <input
                          appOnly="digits"
                          type="number"
                          class="field-input w-20"
                          min="1"
                          max="99"
                          [attr.aria-label]="'จำนวน ' + item.productName"
                          [value]="item.quantity"
                          [disabled]="busy()"
                          (change)="changeQuantity(item, $any($event.target))"
                        />
                        <button
                          type="button"
                          class="font-medium text-danger hover:underline"
                          [disabled]="busy()"
                          (click)="remove(item)"
                        >
                          ลบ
                        </button>
                      </div>
                    </div>
                    <p class="font-semibold text-brand-primary">{{ price(item.lineTotal) }}</p>
                  </li>
                }
              </ul>
            </section>
          }
        </div>

        <div class="space-y-4">
          <section class="panel space-y-3 text-sm" aria-labelledby="coupon-heading">
            <h2 id="coupon-heading" class="font-bold">คูปองส่วนลด</h2>
            @if (quota.hasValue()) {
              <p class="text-xs text-ink-muted" data-testid="member-quota">
                @if (quota.value(); as member) {
                  สมาชิก {{ tiers[member.tier] }} · ใช้คูปองสมาชิกแล้ว {{ member.used }} /
                  {{ member.monthlyQuota }} ครั้งในเดือนนี้
                } @else {
                  คูปองสมาชิกใช้ได้เมื่อ
                  <a
                    routerLink="/membership"
                    class="font-medium text-brand-primary hover:underline"
                  >
                    สมัครสมาชิก
                  </a>
                }
              </p>
            }
            <form
              class="flex gap-2"
              (submit)="$event.preventDefault(); applyCoupon(code.value); code.value = ''"
            >
              <input
                #code
                appOnly="code"
                class="field-input uppercase"
                aria-label="รหัสคูปอง"
                placeholder="รหัสคูปอง"
                maxlength="20"
              />
              <app-shop-button type="submit" variant="secondary">ใช้</app-shop-button>
            </form>
            @if (preview.isLoading()) {
              <p class="text-xs text-ink-muted" role="status">กำลังคำนวณส่วนลด…</p>
            } @else if (preview.error()) {
              <div role="alert">
                <p class="text-danger">{{ message(preview.error()) }}</p>
                <button
                  type="button"
                  class="mt-1 font-medium text-brand-primary hover:underline"
                  (click)="couponCodes.set([])"
                >
                  ไม่ใช้คูปอง
                </button>
              </div>
            }
            @if (quote(); as quote) {
              <ul class="space-y-2" aria-live="polite">
                @for (coupon of quote.appliedCoupons; track coupon.code) {
                  <li class="flex items-start justify-between gap-2" data-testid="applied-coupon">
                    <span>
                      <span class="font-semibold">{{ coupon.code }}</span>
                      −{{ price(coupon.discount) }}
                      @if (coupon.replacement) {
                        <span class="block text-xs text-ink-muted">
                          ระบบเลือกคูปองแพลตฟอร์มที่คุ้มที่สุดให้แทนคูปองร้าน
                        </span>
                      }
                    </span>
                    @if (!coupon.replacement) {
                      <button
                        type="button"
                        class="font-medium text-danger hover:underline"
                        [attr.aria-label]="'เอาคูปอง ' + coupon.code + ' ออก'"
                        (click)="removeCoupon(coupon.code)"
                      >
                        เอาออก
                      </button>
                    }
                  </li>
                }
                @for (coupon of quote.removedCoupons; track coupon.code) {
                  <li class="flex items-start justify-between gap-2" data-testid="removed-coupon">
                    <span>
                      <span class="font-semibold line-through">{{ coupon.code }}</span>
                      <span class="block text-xs text-danger">{{ reasons[coupon.reason] }}</span>
                    </span>
                    <button
                      type="button"
                      class="font-medium text-danger hover:underline"
                      [attr.aria-label]="'เอาคูปอง ' + coupon.code + ' ออก'"
                      (click)="removeCoupon(coupon.code)"
                    >
                      เอาออก
                    </button>
                  </li>
                }
              </ul>
            }
            @if (offers().length > 0) {
              <ul class="max-h-56 space-y-2 overflow-y-auto border-t border-border-subtle pt-3">
                @for (coupon of offers(); track coupon.id) {
                  <li class="flex items-center justify-between gap-2" data-testid="coupon-offer">
                    <span>
                      <span class="font-semibold">{{ coupon.code }}</span>
                      <span class="block text-xs text-ink-muted">
                        {{ coupon.issuer === 'SHOP' ? 'คูปองร้าน' : 'คูปองแพลตฟอร์ม' }} ·
                        {{ describe(coupon) }}
                      </span>
                    </span>
                    <button
                      type="button"
                      class="shrink-0 font-medium text-brand-primary hover:underline"
                      [attr.aria-label]="'ใช้คูปอง ' + coupon.code"
                      (click)="applyCoupon(coupon.code)"
                    >
                      ใช้
                    </button>
                  </li>
                }
              </ul>
            }
          </section>

          <form class="panel space-y-3 text-sm" [formGroup]="address" (ngSubmit)="checkout()">
            <h2 class="font-bold">ที่อยู่จัดส่ง</h2>
            @if (savedAddresses().length > 0) {
              <fieldset class="space-y-2">
                <legend class="sr-only">เลือกที่อยู่</legend>
                @for (item of savedAddresses(); track item.id) {
                  <label class="flex items-start gap-2" data-testid="address-choice">
                    <input
                      type="radio"
                      name="saved-address"
                      class="mt-1 accent-brand-primary"
                      [checked]="chosenAddress()?.id === item.id"
                      (change)="chosenAddressId.set(item.id)"
                    />
                    <span class="min-w-0">
                      <span class="font-medium">{{ item.recipientName }}</span>
                      <span class="text-ink-muted"> · {{ phone(item.phone) }}</span>
                      <span class="block break-words text-ink-muted">{{ item.address }}</span>
                    </span>
                  </label>
                }
                <label class="flex items-start gap-2">
                  <input
                    type="radio"
                    name="saved-address"
                    class="mt-1 accent-brand-primary"
                    [checked]="!chosenAddress()"
                    (change)="chosenAddressId.set('')"
                  />
                  ส่งไปที่อยู่อื่น
                </label>
              </fieldset>
            }
            @if (!chosenAddress()) {
              <app-address-fields [form]="address" />
              @if (canSaveAddress()) {
                <label class="flex items-center gap-2">
                  <input
                    type="checkbox"
                    class="accent-brand-primary"
                    [checked]="saveAddress()"
                    (change)="saveAddress.set(!saveAddress())"
                  />
                  บันทึกที่อยู่นี้ไว้ใช้ครั้งต่อไป
                </label>
              }
            }
            <dl class="grid grid-cols-2 gap-1 border-t border-border-subtle pt-3">
              <dt class="text-ink-muted">สินค้า {{ selected().size }} รายการ</dt>
              <dd class="text-right">{{ price(totals().merchandise) }}</dd>
              <dt class="text-ink-muted">ค่าจัดส่ง</dt>
              <dd class="text-right">{{ price(totals().shipping) }}</dd>
              @if (quote(); as quote) {
                @if (quote.productDiscount > 0) {
                  <dt class="text-ink-muted">ส่วนลดสินค้า</dt>
                  <dd class="text-right">
                    <span class="discount">−{{ price(quote.productDiscount) }}</span>
                  </dd>
                }
                @if (quote.shippingDiscount > 0) {
                  <dt class="text-ink-muted">ส่วนลดค่าส่ง</dt>
                  <dd class="text-right">
                    <span class="discount">−{{ price(quote.shippingDiscount) }}</span>
                  </dd>
                }
              }
              <dt class="font-bold">รวมทั้งหมด</dt>
              <dd data-testid="cart-total" class="text-right text-lg font-bold text-brand-primary">
                {{ price(quote()?.grandTotal ?? totals().grand) }}
              </dd>
            </dl>
            @if (error()) {
              <p class="text-danger" role="alert">{{ error() }}</p>
            }
            <app-shop-button
              type="submit"
              [disabled]="busy() || selected().size === 0 || awaitingQuote()"
            >
              {{ busy() ? 'กำลังดำเนินการ…' : 'สั่งซื้อ' }}
            </app-shop-button>
          </form>
        </div>
      </div>
    }
  `,
})
export class CartPageComponent {
  private readonly api = inject(ShopApi);
  private readonly router = inject(Router);

  readonly cart = httpResource<Cart>(() => '/api/v1/cart');
  /** The items that the customer wants to buy right now; null for the whole cart. */
  private readonly only = asSet(inject(ActivatedRoute).snapshot.queryParamMap.get('only'));
  private readonly toggled = signal<ReadonlySet<string>>(new Set());
  private readonly currentCart = computed(() =>
    this.cart.hasValue() ? this.cart.value() : EMPTY_CART,
  );
  readonly selected = computed<ReadonlySet<string>>(
    () => new Set(buyableIds(this.currentCart(), this.toggled(), this.only)),
  );
  readonly totals = computed(() => selectedTotals(this.currentCart(), this.selected()));

  /** As the customer asked for them, latest first. Kept when one does not apply: it may again later. */
  readonly couponCodes = signal<readonly string[]>([]);
  readonly preview = resource({
    params: () => {
      const couponCodes = this.couponCodes();
      const variantIds = [...this.selected()];
      return couponCodes.length > 0 && variantIds.length > 0
        ? { couponCodes, variantIds }
        : undefined;
    },
    loader: ({ params }) => this.api.previewCheckout(params.variantIds, params.couponCodes),
  });
  readonly quote = computed(() => (this.preview.hasValue() ? this.preview.value() : undefined));
  readonly awaitingQuote = computed(
    () => this.preview.isLoading() || this.preview.error() !== undefined,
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
  readonly price = formatPrice;
  readonly shipping = shopShipping;
  readonly buyable = isBuyable;
  readonly message = problemMessage;
  readonly phone = formatPhone;
  readonly reasons = COUPON_REJECTION_LABELS;
  readonly describe = describeCoupon;
  readonly tiers = TIER_NAMES;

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

  async changeQuantity(item: CartItem, input: HTMLInputElement): Promise<void> {
    const quantity = input.valueAsNumber;
    if (!Number.isInteger(quantity) || quantity < 1 || quantity > 99) {
      input.value = String(item.quantity);
      return;
    }
    await this.run(() => this.api.setCartQuantity(item.variantId, quantity));
    this.cart.reload();
  }

  async remove(item: CartItem): Promise<void> {
    await this.run(() => this.api.removeFromCart(item.variantId));
    this.cart.reload();
  }

  async checkout(): Promise<void> {
    const saved = this.chosenAddress();
    this.address.markAllAsTouched();
    if (!saved && this.address.invalid) {
      this.error.set('กรุณากรอกที่อยู่จัดส่งและเบอร์โทรให้ถูกต้อง');
      return;
    }
    const { recipientName, phone, address } = saved ?? this.address.getRawValue();
    const quote = this.quote();
    const request = {
      variantIds: [...this.selected()],
      couponCodes: quote?.appliedCoupons.map((coupon) => coupon.code) ?? [],
      expectedTotal: quote?.grandTotal ?? this.totals().grand,
      recipientName,
      phone,
      address,
    };
    const serialized = JSON.stringify(request);
    if (this.attempt.request !== serialized) {
      this.attempt = { request: serialized, key: crypto.randomUUID() };
    }
    await this.run(async () => {
      const placed = await this.api.placeCheckout(request, this.attempt.key);
      if (!saved && this.saveAddress() && this.canSaveAddress()) {
        // The order is placed, so a failure here must not look like a failed order
        await this.api.saveAddress({ recipientName, phone, address }).catch(() => undefined);
      }
      await this.router.navigate(['/checkout', placed.id]);
    });
    if (this.error()) {
      this.cart.reload(); // Show the price or stock that changed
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
