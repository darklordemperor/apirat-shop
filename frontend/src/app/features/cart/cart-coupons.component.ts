import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CheckoutPreview, Coupon, MemberQuota } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatPrice } from '../../shared/format-price';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { COUPON_REJECTION_LABELS, describeCoupon } from '../coupons/coupon-text';
import { TIER_NAMES } from '../membership/membership-text';

/** The coupons of the cart: those in use, those that do not apply, and those that could be used. */
@Component({
  selector: 'app-cart-coupons',
  imports: [OnlyCharactersDirective, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <section class="panel space-y-3 text-sm" aria-labelledby="coupon-heading">
      <!-- Beside the heading: a line of its own would move the page with every choice -->
      <div class="flex items-baseline justify-between gap-2">
        <h2 i18n id="coupon-heading" class="font-bold">คูปองส่วนลด</h2>
        @if (loading()) {
          <p i18n class="text-xs text-ink-muted" role="status">กำลังคำนวณยอดรวม…</p>
        }
      </div>
      @if (quota() !== undefined) {
        <p class="text-xs text-ink-muted" data-testid="member-quota">
          @if (quota(); as member) {
            <ng-container i18n
              >สมาชิก {{ tiers[member.tier] }} · ใช้คูปองสมาชิกแล้ว {{ member.used }} /
              {{ member.monthlyQuota }} ครั้งในเดือนนี้</ng-container
            >
          } @else {
            <ng-container i18n>คูปองสมาชิกใช้ได้เมื่อ </ng-container>
            <a i18n routerLink="/membership" class="font-medium text-brand-primary hover:underline">
              สมัครสมาชิก
            </a>
          }
        </p>
      }
      <form
        class="flex gap-2"
        (submit)="$event.preventDefault(); applied.emit(code.value); code.value = ''"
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
            @if (chosen()) {
              <button i18n type="button" class="hover:underline" (click)="cleared.emit()">
                ไม่ใช้คูปอง
              </button>
            }
          </div>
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
                  <span i18n class="block text-xs text-ink-muted">
                    ระบบเลือกคูปองแพลตฟอร์มที่คุ้มที่สุดให้แทนคูปองร้าน
                  </span>
                }
              </span>
              @if (!coupon.replacement) {
                <button
                  i18n
                  type="button"
                  class="font-medium text-danger hover:underline"
                  ariaLabel="เอาคูปอง {{ coupon.code }} ออก"
                  i18n-ariaLabel
                  (click)="removed.emit(coupon.code)"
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
                i18n
                type="button"
                class="font-medium text-danger hover:underline"
                ariaLabel="เอาคูปอง {{ coupon.code }} ออก"
                i18n-ariaLabel
                (click)="removed.emit(coupon.code)"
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
                  @if (coupon.issuer === 'SHOP') {
                    <ng-container i18n>คูปองร้าน</ng-container>
                  } @else {
                    <ng-container i18n>คูปองแพลตฟอร์ม</ng-container>
                  }
                  ·
                  {{ describe(coupon) }}
                </span>
              </span>
              <button
                i18n
                type="button"
                class="shrink-0 font-medium text-brand-primary hover:underline"
                ariaLabel="ใช้คูปอง {{ coupon.code }}"
                i18n-ariaLabel
                (click)="applied.emit(coupon.code)"
              >
                ใช้
              </button>
            </li>
          }
        </ul>
      }
    </section>
  `,
})
export class CartCouponsComponent {
  readonly quote = input.required<CheckoutPreview | undefined>();
  readonly offers = input.required<readonly Coupon[]>();
  /** Null without a membership, undefined while nobody knows. */
  readonly quota = input.required<MemberQuota | null | undefined>();
  readonly loading = input.required<boolean>();
  /** Why there is no price. */
  readonly error = input.required<unknown>();
  /** Whether the customer asked for any coupon. */
  readonly chosen = input.required<boolean>();
  /** As it was typed. */
  readonly applied = output<string>();
  readonly removed = output<string>();
  readonly cleared = output<void>();
  readonly retried = output<void>();

  readonly price = formatPrice;
  readonly message = problemMessage;
  readonly reasons = COUPON_REJECTION_LABELS;
  readonly describe = describeCoupon;
  readonly tiers = TIER_NAMES;
}
