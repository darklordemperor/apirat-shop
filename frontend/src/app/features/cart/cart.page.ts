import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Cart, CartItem } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPrice } from '../../shared/format-price';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { buyableIds, isBuyable, selectedTotals } from './cart-selection';

const EMPTY_CART: Cart = { shops: [] };

@Component({
  selector: 'app-cart-page',
  imports: [ReactiveFormsModule, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="text-xl font-bold text-ink-primary">ตะกร้าสินค้า</h1>

    @if (cart.error()) {
      <div class="panel mt-4 text-sm" role="alert">
        <p class="mb-3 text-brand-pink">{{ message(cart.error()) }}</p>
        <app-shop-button variant="secondary" (pressed)="cart.reload()">ลองใหม่</app-shop-button>
      </div>
    } @else if (!cart.hasValue()) {
      <p class="mt-4 text-sm text-ink-muted" role="status">กำลังโหลด…</p>
    } @else if (cart.value().shops.length === 0) {
      <div class="panel mt-4 text-center text-sm text-ink-muted">
        <p>ยังไม่มีสินค้าในตะกร้า</p>
        <a routerLink="/" class="mt-2 inline-block font-semibold text-brand-violet hover:underline">
          เลือกซื้อสินค้า →
        </a>
      </div>
    } @else {
      <div class="mt-4 grid items-start gap-4 lg:grid-cols-[1fr_22rem]">
        <div class="space-y-4">
          @for (shop of cart.value().shops; track shop.shopId) {
            <section class="panel" data-testid="cart-shop">
              <h2 class="font-bold">{{ shop.shopName }}</h2>
              <p class="text-xs text-ink-muted">ค่าจัดส่ง {{ price(shop.shippingFee) }}</p>
              <ul>
                @for (item of shop.items; track item.variantId) {
                  <li
                    class="mt-3 flex items-start gap-3 border-t border-border-subtle pt-3 text-sm"
                    data-testid="cart-item"
                  >
                    <input
                      type="checkbox"
                      class="mt-1 accent-brand-violet"
                      [attr.aria-label]="'เลือก ' + item.productName"
                      [checked]="selected().has(item.variantId)"
                      [disabled]="!buyable(item)"
                      (change)="toggle(item.variantId)"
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
                      <p class="text-xs text-ink-muted">{{ price(item.unitPrice) }} / ชิ้น</p>
                      @if (!item.sellable) {
                        <p class="text-xs font-semibold text-brand-pink">สินค้านี้หยุดขายแล้ว</p>
                      } @else if (item.available === 0) {
                        <p class="text-xs font-semibold text-brand-pink">สินค้าหมด</p>
                      } @else if (item.available < item.quantity) {
                        <p class="text-xs font-semibold text-brand-pink">
                          เหลือ {{ item.available }} ชิ้น กรุณาลดจำนวน
                        </p>
                      }
                      <div class="mt-2 flex items-center gap-3">
                        <input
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
                          class="font-medium text-brand-pink hover:underline"
                          [disabled]="busy()"
                          (click)="remove(item)"
                        >
                          ลบ
                        </button>
                      </div>
                    </div>
                    <p class="font-semibold text-brand-violet">{{ price(item.lineTotal) }}</p>
                  </li>
                }
              </ul>
            </section>
          }
        </div>

        <form class="panel space-y-3 text-sm" [formGroup]="address" (ngSubmit)="checkout()">
          <h2 class="font-bold">ที่อยู่จัดส่ง</h2>
          <label class="block font-medium">
            ชื่อผู้รับ
            <input
              class="field-input mt-1"
              autocomplete="name"
              maxlength="100"
              formControlName="recipientName"
            />
          </label>
          <label class="block font-medium">
            เบอร์โทรศัพท์
            <input class="field-input mt-1" type="tel" autocomplete="tel" formControlName="phone" />
          </label>
          <label class="block font-medium">
            ที่อยู่
            <textarea
              class="field-input mt-1"
              rows="3"
              autocomplete="street-address"
              maxlength="500"
              formControlName="address"
            ></textarea>
          </label>
          <dl class="grid grid-cols-2 gap-1 border-t border-border-subtle pt-3">
            <dt class="text-ink-muted">สินค้า {{ selected().size }} รายการ</dt>
            <dd class="text-right">{{ price(totals().merchandise) }}</dd>
            <dt class="text-ink-muted">ค่าจัดส่ง</dt>
            <dd class="text-right">{{ price(totals().shipping) }}</dd>
            <dt class="font-bold">รวมทั้งหมด</dt>
            <dd data-testid="cart-total" class="text-right text-lg font-bold text-brand-violet">
              {{ price(totals().grand) }}
            </dd>
          </dl>
          @if (error()) {
            <p class="text-brand-pink" role="alert">{{ error() }}</p>
          }
          <app-shop-button type="submit" [disabled]="busy() || selected().size === 0">
            {{ busy() ? 'กำลังดำเนินการ…' : 'สั่งซื้อ' }}
          </app-shop-button>
        </form>
      </div>
    }
  `,
})
export class CartPageComponent {
  private readonly api = inject(ShopApi);
  private readonly router = inject(Router);

  readonly cart = httpResource<Cart>(() => '/api/v1/cart');
  private readonly deselected = signal<ReadonlySet<string>>(new Set());
  private readonly currentCart = computed(() =>
    this.cart.hasValue() ? this.cart.value() : EMPTY_CART,
  );
  readonly selected = computed<ReadonlySet<string>>(
    () => new Set(buyableIds(this.currentCart(), this.deselected())),
  );
  readonly totals = computed(() => selectedTotals(this.currentCart(), this.selected()));

  readonly busy = signal(false);
  readonly error = signal('');
  readonly price = formatPrice;
  readonly buyable = isBuyable;
  readonly message = problemMessage;

  readonly address = new FormGroup({
    recipientName: requiredText(),
    phone: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/^\+?[0-9][0-9 -]{7,18}$/)],
    }),
    address: requiredText(),
  });

  /** Kept while the same request is retried, so a lost response can never place two checkouts. */
  private attempt = { request: '', key: '' };

  toggle(variantId: string): void {
    this.deselected.update((current) => {
      const next = new Set(current);
      if (!next.delete(variantId)) {
        next.add(variantId);
      }
      return next;
    });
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
    if (this.address.invalid) {
      this.error.set('กรุณากรอกที่อยู่จัดส่งและเบอร์โทรให้ถูกต้อง');
      return;
    }
    const request = {
      variantIds: [...this.selected()],
      expectedTotal: this.totals().grand,
      ...this.address.getRawValue(),
    };
    const serialized = JSON.stringify(request);
    if (this.attempt.request !== serialized) {
      this.attempt = { request: serialized, key: crypto.randomUUID() };
    }
    await this.run(async () => {
      const placed = await this.api.placeCheckout(request, this.attempt.key);
      await this.router.navigate(['/checkout', placed.id]);
    });
    if (this.error()) {
      this.cart.reload(); // Show the price or stock that changed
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

function requiredText(): FormControl<string> {
  return new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.pattern(/\S/)],
  });
}
