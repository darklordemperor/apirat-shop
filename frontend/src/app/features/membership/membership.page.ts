import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';
import {
  MemberQuota,
  MemberTier,
  PaymentChoice,
  SubscriptionOffer,
  SubscriptionOverview,
} from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPrice } from '../../shared/format-price';
import { PaymentSimulatorComponent } from '../../shared/ui/payment-simulator.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { MembershipRenewalComponent } from './membership-renewal.component';
import { describeOffer, formatDate, PERIOD_NAMES, TIER_NAMES } from './membership-text';

const POLL_MS = 1000;

const TIER_COUPONS = {
  BRONZE: $localize`คูปอง Bronze`,
  SILVER: $localize`คูปอง Bronze และ Silver`,
  GOLD: $localize`คูปองสมาชิกทุกระดับ`,
} satisfies Record<MemberTier, string>;

@Component({
  selector: 'app-membership-page',
  imports: [
    MembershipRenewalComponent,
    PaymentSimulatorComponent,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">สมาชิก Apirat Shop</h1>

      @if (overview.hasValue()) {
        @let member = overview.value();
        <div class="panel text-sm" data-testid="membership-status">
          @if (member.current; as term) {
            <p class="text-lg font-bold text-brand-primary">
              {{ tiers[term.tier] }} · {{ periods[term.period] }}
            </p>
            <p i18n class="text-ink-muted">ใช้ได้ถึง {{ date(term.endsAt) }}</p>
            @if (usage(); as usage) {
              <p i18n class="mt-2">
                ใช้คูปองสมาชิกแล้ว {{ usage.used }} / {{ usage.monthlyQuota }} ครั้ง · เริ่มนับใหม่
                {{ date(usage.periodEnd) }}
              </p>
            }
          } @else {
            <p i18n>ยังไม่ได้เป็นสมาชิก เลือกแพ็กเกจเพื่อใช้คูปองพิเศษทุกเดือน</p>
          }
          @if (member.next; as term) {
            <p i18n class="mt-2">
              รอบถัดไป: {{ tiers[term.tier] }} {{ periods[term.period] }} เริ่ม
              {{ date(term.startsAt) }}
            </p>
          }
        </div>

        @if (member.renewal; as renewal) {
          <app-membership-renewal
            [renewal]="renewal"
            [busy]="busy()"
            (changed)="setRenewal($event)"
          />
        }

        @if (member.pendingPurchase; as purchase) {
          <div class="panel" data-testid="membership-payment">
            <h2 i18n class="text-lg font-bold">
              รอชำระเงิน {{ price(purchase.amount) }} · {{ tiers[purchase.tier] }}
              {{ periods[purchase.period] }}
            </h2>
            @if (decidedPurchase() === purchase.id) {
              <p i18n class="mt-3 text-sm font-medium text-brand-primary" role="status">
                กำลังยืนยันการชำระเงิน…
              </p>
            } @else {
              <app-payment-simulator
                [amount]="purchase.amount"
                [disabled]="busy()"
                [timedOut]="timedOut()"
                (pay)="pay(purchase.id, $event)"
              />
            }
          </div>
        }
        @if (notice()) {
          <p class="panel text-sm font-medium" role="status">{{ notice() }}</p>
        }
        @if (error()) {
          <p class="panel text-sm text-danger" role="alert">{{ error() }}</p>
        }

        <ul class="grid gap-4 md:grid-cols-3">
          @for (plan of plans(); track plan.tier) {
            <li class="panel flex flex-col gap-3 text-sm" [attr.data-testid]="'plan-' + plan.tier">
              <h2 class="text-lg font-bold">{{ tiers[plan.tier] }}</h2>
              <p i18n>
                {{ price(plan.monthlyPrice) }} / เดือน<br />
                {{ price(plan.annualPrice) }} / ปี
              </p>
              <p i18n class="flex-1 text-ink-muted">
                {{ tierCoupons[plan.tier] }}<br />
                {{ plan.monthlyCouponQuota }} ครั้งต่อเดือน ไม่ทบเดือนถัดไป
              </p>
              @for (offer of plan.offers; track offer.period) {
                <app-shop-button
                  variant="secondary"
                  [disabled]="busy() || decidedPurchase() !== null"
                  (pressed)="choose(offer)"
                >
                  {{ describe(offer) }}
                </app-shop-button>
              }
            </li>
          }
        </ul>
        <p i18n class="text-xs text-ink-muted">
          อัปเกรดมีผลทันทีหลังชำระเงิน จ่ายเฉพาะส่วนต่างของเวลาที่เหลือ และคงรอบบิลเดิม
          ส่วนการต่ออายุหรือลดระดับเริ่มในรอบถัดไป จ่ายล่วงหน้าได้ 1 รอบ
        </p>
      } @else if (overview.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(overview.error()) }}</p>
      } @else {
        <app-skeleton class="panel" shape="lines" [count]="2" />
        <div class="grid gap-4 md:grid-cols-3">
          <app-skeleton class="panel" shape="lines" [count]="8" />
          <app-skeleton class="panel" shape="lines" [count]="8" />
          <app-skeleton class="panel" shape="lines" [count]="8" />
        </div>
      }
    </section>
  `,
})
export class MembershipPageComponent {
  private readonly api = inject(ShopApi);

  readonly overview = httpResource<SubscriptionOverview>(() => '/api/v1/subscriptions/me');
  private readonly quota = httpResource<MemberQuota | null>(() => '/api/v1/coupons/quota');
  /** An error only hides the numbers. */
  readonly usage = computed(() => (this.quota.hasValue() ? this.quota.value() : null));
  readonly plans = computed(() => {
    const { plans, offers } = this.overview.hasValue()
      ? this.overview.value()
      : { plans: [], offers: [] };
    return plans.map((plan) => ({
      ...plan,
      offers: offers.filter((offer) => offer.tier === plan.tier),
    }));
  });

  readonly busy = signal(false);
  /** Its charge was decided; the membership changes as soon as that event reaches user-service. */
  readonly decidedPurchase = signal<string | null>(null);
  private outcomeNotice = '';
  readonly timedOut = signal(false);
  readonly notice = signal('');
  readonly error = signal('');

  readonly tiers = TIER_NAMES;
  readonly periods = PERIOD_NAMES;
  readonly tierCoupons = TIER_COUPONS;
  readonly date = formatDate;
  readonly price = formatPrice;
  readonly describe = describeOffer;
  readonly message = problemMessage;

  constructor() {
    // Each finished load schedules the next one until the decided purchase is no longer pending.
    effect((onCleanup) => {
      const decided = this.decidedPurchase();
      if (decided === null || !this.overview.hasValue() || this.overview.isLoading()) {
        return;
      }
      if (this.overview.value().pendingPurchase?.id === decided) {
        const timer = setTimeout(() => this.overview.reload(), POLL_MS);
        onCleanup(() => clearTimeout(timer));
        return;
      }
      this.decidedPurchase.set(null);
      this.notice.set(this.outcomeNotice);
      this.quota.reload();
    });
  }

  /** Fixes the price. Nothing is charged before the customer pays. */
  async choose(offer: SubscriptionOffer): Promise<void> {
    await this.run(() => this.api.startSubscriptionPurchase(offer.tier, offer.period));
    this.overview.reload();
  }

  async setRenewal(active: boolean): Promise<void> {
    await this.run(() => this.api.setSubscriptionRenewal(active));
    this.overview.reload();
  }

  async pay(purchaseId: string, choice: PaymentChoice): Promise<void> {
    await this.run(async () => {
      const payment = await this.api.pay(purchaseId, choice, crypto.randomUUID());
      if (payment.status === 'PROCESSING') {
        this.timedOut.set(true);
        return;
      }
      this.outcomeNotice =
        payment.status === 'SUCCEEDED'
          ? $localize`ชำระเงินเรียบร้อย อัปเดตสมาชิกแล้ว`
          : $localize`การชำระเงินถูกปฏิเสธ ยังไม่มีการเก็บเงิน เลือกแพ็กเกจเพื่อลองใหม่ได้`;
      this.decidedPurchase.set(purchaseId);
    });
    if (this.error()) {
      this.overview.reload();
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    this.timedOut.set(false);
    try {
      await action();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
