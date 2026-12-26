import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SubscriptionRenewal } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { formatDate, PERIOD_NAMES, TIER_NAMES } from './membership-text';

/** Switches the renewal from the wallet on and off. Says what it costs before the customer agrees. */
@Component({
  selector: 'app-membership-renewal',
  host: { class: 'block' },
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let next = renewal();
    <section class="panel space-y-2 text-sm" aria-labelledby="renewal-title">
      <h2 i18n id="renewal-title" class="font-bold">ต่ออายุอัตโนมัติ</h2>
      @if (next.active) {
        <p i18n data-testid="renewal-next">
          เปิดอยู่ จะหัก {{ price(next.amount) }} จากกระเป๋าเงินวันที่ {{ date(next.chargesAt) }} เพื่อต่อ
          {{ tiers[next.tier] }} {{ periods[next.period] }}
        </p>
        @if (next.failed) {
          <p class="text-danger" role="alert">
            <ng-container i18n>เงินในกระเป๋าไม่พอ ระบบจะลองหักใหม่ตามวันด้านบน</ng-container>
            <a i18n routerLink="/wallet" class="ml-1 font-semibold underline">เติมเงิน</a>
          </p>
        }
        <app-shop-button variant="secondary" [disabled]="busy()" (pressed)="changed.emit(false)">
          <ng-container i18n>ปิดการต่ออายุ</ng-container>
        </app-shop-button>
      } @else {
        <p i18n class="text-ink-muted">
          ปิดอยู่ สมาชิกจะหมดอายุเอง ถ้าเปิด ระบบจะหัก {{ price(next.amount) }} จากกระเป๋าเงินราววันที่
          {{ date(next.chargesAt) }} เพื่อต่อ {{ tiers[next.tier] }} {{ periods[next.period] }}
          และทำแบบนี้ทุกรอบ มีแจ้งเตือนก่อนหักอย่างน้อย 1 วัน และปิดได้ทุกเมื่อ
        </p>
        <app-shop-button variant="secondary" [disabled]="busy()" (pressed)="changed.emit(true)">
          <ng-container i18n>เปิดการต่ออายุ</ng-container>
        </app-shop-button>
      }
    </section>
  `,
})
export class MembershipRenewalComponent {
  readonly renewal = input.required<SubscriptionRenewal>();
  readonly busy = input.required<boolean>();
  readonly changed = output<boolean>();

  readonly tiers = TIER_NAMES;
  readonly periods = PERIOD_NAMES;
  readonly date = formatDate;
  readonly price = formatPrice;
}
