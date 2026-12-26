import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  model,
  output,
  resource,
  signal,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { CheckoutPreview, Coupon, MemberQuota, PreviewRequest } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPrice } from '../../shared/format-price';
import { BottomSheetComponent } from '../../shared/ui/bottom-sheet.component';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { COUPON_REJECTION_LABELS, describeCoupon } from '../coupons/coupon-text';
import { TIER_NAMES } from '../membership/membership-text';
import { MAX_REQUESTED_COUPONS } from './checkout-quote';

/**
 * A row with the coupons in use. It opens a sheet to choose them, which offers only those that this customer can use for
 * the selected goods.
 */
@Component({
  selector: 'app-cart-coupons',
  imports: [
    BottomSheetComponent,
    OnlyCharactersDirective,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block text-sm' },
  template: `
    <button
      type="button"
      class="flex min-h-10 w-full items-center gap-2 text-left disabled:opacity-50"
      data-testid="open-coupons"
      aria-haspopup="dialog"
      [disabled]="!request()"
      (click)="open.set(true)"
    >
      <svg
        aria-hidden="true"
        viewBox="0 0 24 24"
        class="size-5 shrink-0 fill-none stroke-brand-primary stroke-[1.75] [stroke-linecap:round] [stroke-linejoin:round]"
      >
        <path
          d="M4 6h16a1 1 0 0 1 1 1v3a2 2 0 0 0 0 4v3a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-3a2 2 0 0 0 0-4V7a1 1 0 0 1 1-1zM14 6v2m0 3v2m0 3v2"
        />
      </svg>
      <span i18n class="shrink-0 font-medium">คูปองส่วนลด</span>
      <span class="min-w-0 flex-1 truncate text-right" aria-live="polite">
        @if (applied().length > 0) {
          <span class="text-ink-muted">{{ appliedCodes() }}</span>&ngsp;
          <span class="discount ml-1">−{{ price(discount()) }}</span>
        } @else if (rejected().length > 0) {
          <span i18n class="text-danger">ใช้กับสินค้าที่เลือกไม่ได้</span>
        } @else {
          <span i18n class="text-ink-muted">เลือกหรือใส่รหัส</span>
        }
      </span>
      <span aria-hidden="true" class="shrink-0 text-ink-muted">›</span>
    </button>

    <app-bottom-sheet [(open)]="open" heading="คูปองส่วนลด" i18n-heading>
      <div class="space-y-4 text-sm">
        @if (quota.hasValue()) {
          <p class="text-xs text-ink-muted" data-testid="member-quota">
            @if (quota.value(); as member) {
              <ng-container i18n
                >สมาชิก {{ tiers[member.tier] }} · ใช้คูปองสมาชิกแล้ว {{ member.used }} /
                {{ member.monthlyQuota }} ครั้งในเดือนนี้</ng-container
              >
            } @else {
              <ng-container i18n>คูปองสมาชิกใช้ได้เมื่อ </ng-container>
              <a
                i18n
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
          (submit)="$event.preventDefault(); use(code.value); code.value = ''"
        >
          <input
            #code
            appOnly="code"
            class="field-input uppercase"
            aria-label="รหัสคูปอง"
            i18n-aria-label
            placeholder="รหัสคูปอง"
            i18n-placeholder
            maxlength="20"
          />
          <app-shop-button i18n type="submit" variant="secondary">ใช้</app-shop-button>
        </form>
        @if (!loading() && error()) {
          <div role="alert">
            <p class="text-danger">{{ message(error()) }}</p>
            <div class="mt-1 flex gap-4 font-medium text-brand-primary">
              <button i18n type="button" class="hover:underline" (click)="retried.emit()">
                ลองใหม่
              </button>
              @if (codes().length > 0) {
                <button i18n type="button" class="hover:underline" (click)="codes.set([])">
                  ไม่ใช้คูปอง
                </button>
              }
            </div>
          </div>
        }
        @if (applied().length > 0 || rejected().length > 0) {
          <ul class="space-y-2" aria-live="polite">
            @for (coupon of applied(); track coupon.code) {
              <li
                class="flex items-start justify-between gap-2 rounded-xl border border-brand-primary p-3"
                data-testid="applied-coupon"
              >
                <span>
                  <span class="font-semibold">✓ {{ coupon.code }}</span>
                  −{{ price(coupon.discount) }}
                  @if (coupon.replacement) {
                    <span i18n class="block text-xs text-ink-muted">
                      ระบบเลือกคูปองแพลตฟอร์มที่คุ้มที่สุดให้แทนคูปองร้าน
                    </span>
                  }
                </span>
                @if (!coupon.replacement) {
                  <button
                    i18n
                    type="button"
                    class="shrink-0 font-medium text-danger hover:underline"
                    ariaLabel="เอาออก: {{ coupon.code }}"
                    i18n-ariaLabel
                    (click)="remove(coupon.code)"
                  >
                    เอาออก
                  </button>
                }
              </li>
            }
            @for (coupon of rejected(); track coupon.code) {
              <li class="flex items-start justify-between gap-2 px-3" data-testid="removed-coupon">
                <span>
                  <span class="font-semibold line-through">{{ coupon.code }}</span>
                  <span class="block text-xs text-danger">{{ reasons[coupon.reason] }}</span>
                </span>
                <button
                  i18n
                  type="button"
                  class="shrink-0 font-medium text-danger hover:underline"
                  ariaLabel="เอาออก: {{ coupon.code }}"
                  i18n-ariaLabel
                  (click)="remove(coupon.code)"
                >
                  เอาออก
                </button>
              </li>
            }
          </ul>
        }
        <section aria-labelledby="usable-coupons">
          <h3 i18n id="usable-coupons" class="font-semibold">คูปองที่คุณใช้ได้</h3>
          @if (usable.error()) {
            <p class="mt-2 text-danger" role="alert">{{ message(usable.error()) }}</p>
            <button
              i18n
              type="button"
              class="mt-1 font-medium text-brand-primary hover:underline"
              (click)="usable.reload()"
            >
              ลองใหม่
            </button>
          } @else if (!usable.hasValue()) {
            <app-skeleton class="mt-2" shape="lines" [count]="4" />
          } @else {
            <ul class="mt-2 space-y-2">
              @for (offer of offers(); track offer.coupon.id) {
                <li
                  class="flex items-center justify-between gap-2 rounded-xl border border-border-subtle p-3"
                  data-testid="coupon-offer"
                >
                  <span class="min-w-0">
                    <span class="font-semibold">{{ offer.coupon.code }}</span>
                    <span class="discount ml-2">−{{ price(offer.discount) }}</span>
                    <span class="block text-xs text-ink-muted">
                      @if (offer.coupon.issuer === 'SHOP') {
                        <ng-container i18n>คูปองร้าน</ng-container>
                      } @else {
                        <ng-container i18n>คูปองแพลตฟอร์ม</ng-container>
                      }
                      ·
                      {{ describe(offer.coupon) }}
                    </span>
                  </span>
                  <button
                    i18n
                    type="button"
                    class="shrink-0 font-medium text-brand-primary hover:underline"
                    ariaLabel="ใช้คูปอง {{ offer.coupon.code }}"
                    i18n-ariaLabel
                    (click)="pick(offer.coupon)"
                  >
                    ใช้
                  </button>
                </li>
              } @empty {
                <li class="text-ink-muted">
                  @if (applied().length > 0) {
                    <ng-container i18n>ไม่มีคูปองอื่นที่ใช้ได้กับสินค้าที่เลือก</ng-container>
                  } @else {
                    <ng-container i18n>ยังไม่มีคูปองที่ใช้ได้กับสินค้าที่เลือก</ng-container>
                  }
                </li>
              }
            </ul>
          }
        </section>
        <app-shop-button class="block [&>button]:w-full" (pressed)="open.set(false)">
          @if (loading()) {
            <ng-container i18n>กำลังคำนวณยอดรวม…</ng-container>
          } @else {
            <ng-container i18n>เสร็จแล้ว</ng-container>
          }
        </app-shop-button>
      </div>
    </app-bottom-sheet>
  `,
})
export class CartCouponsComponent {
  private readonly api = inject(ShopApi);

  /** Undefined when nothing is selected. */
  readonly request = input.required<PreviewRequest | undefined>();
  readonly quote = input.required<CheckoutPreview | undefined>();
  readonly loading = input.required<boolean>();
  /** Why there is no price. */
  readonly error = input.required<unknown>();
  /** As the customer asked for them, latest first. Kept when one does not apply: it may again later. */
  readonly codes = model.required<readonly string[]>();
  readonly retried = output<void>();

  readonly open = signal(false);
  readonly applied = computed(() => this.quote()?.appliedCoupons ?? []);
  readonly rejected = computed(() => this.quote()?.removedCoupons ?? []);
  readonly appliedCodes = computed(() =>
    this.applied()
      .map((coupon) => coupon.code)
      .join(', '),
  );
  readonly discount = computed(() => {
    const quote = this.quote();
    return quote ? quote.productDiscount + quote.shippingDiscount : 0;
  });
  /** Null without a membership. An error only hides the line. */
  readonly quota = httpResource<MemberQuota | null>(() =>
    this.open() ? '/api/v1/coupons/quota' : undefined,
  );
  /** The choice of coupons makes no difference, so it does not load the list again. */
  private readonly goods = computed(
    () => {
      const request = this.request();
      return request && { ...request, couponCodes: [], usePoints: false };
    },
    { equal: (a, b) => JSON.stringify(a) === JSON.stringify(b) },
  );
  readonly usable = resource({
    params: () => (this.open() ? this.goods() : undefined),
    loader: ({ params }) => this.api.findUsableCoupons(params),
  });
  readonly offers = computed(() => {
    const applied = new Set(this.applied().map((coupon) => coupon.code));
    return this.usable.hasValue()
      ? this.usable.value().filter(({ coupon }) => !applied.has(coupon.code))
      : [];
  });

  readonly price = formatPrice;
  readonly message = problemMessage;
  readonly reasons = COUPON_REJECTION_LABELS;
  readonly describe = describeCoupon;
  readonly tiers = TIER_NAMES;

  /** The latest coupon goes first, so it wins over an earlier one of the same type. */
  use(input: string): void {
    const code = input.trim().toUpperCase();
    if (code) {
      this.codes.update((codes) =>
        [code, ...codes.filter((other) => other !== code)].slice(0, MAX_REQUESTED_COUPONS),
      );
    }
  }

  /** Takes the place of those that it cannot be used with, instead of a complaint about them. */
  pick(coupon: Coupon): void {
    const replaced = this.applied()
      .filter((other) => other.type === coupon.type || other.issuer !== coupon.issuer)
      .map((other) => other.code);
    const rejected = this.rejected().map((other) => other.code);
    this.codes.update((codes) =>
      codes.filter((code) => !replaced.includes(code) && !rejected.includes(code)),
    );
    this.use(coupon.code);
  }

  remove(code: string): void {
    this.codes.update((codes) => codes.filter((other) => other !== code));
  }
}
