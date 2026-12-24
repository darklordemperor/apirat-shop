import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ShopHoliday } from '../../core/api/api.models';
import { formatDate } from '../format-date-time';

/** Tells customers when a shop is closed. Nothing when no holiday is planned. */
@Component({
  selector: 'app-shop-holiday',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block empty:hidden' },
  template: `
    @if (holiday(); as planned) {
      @if (planned.closed) {
        <p i18n class="my-1 text-sm font-semibold text-danger" data-testid="shop-closed">
          ร้านหยุดพัก ยังสั่งซื้อไม่ได้ เปิดอีกครั้ง {{ date(planned.opensOn) }}
        </p>
      } @else {
        <p i18n class="my-1 text-sm font-medium text-ink-primary">
          ร้านจะหยุดพักตั้งแต่ {{ date(planned.closedFrom) }} และเปิดอีกครั้ง {{ date(planned.opensOn) }}
        </p>
      }
    }
  `,
})
export class ShopHolidayComponent {
  readonly holiday = input.required<ShopHoliday | null>();
  readonly date = formatDate;
}
