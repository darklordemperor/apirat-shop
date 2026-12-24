import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { Shop, ShopHoliday } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { toDateTimeInput } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { ShopHolidayComponent } from '../../shared/ui/shop-holiday.component';

/** The seller takes days off. */
@Component({
  selector: 'app-shop-holiday-form',
  imports: [ShopButtonComponent, ShopHolidayComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <form
      class="panel space-y-4"
      data-testid="holiday-form"
      (submit)="$event.preventDefault(); plan(from.value, until.value)"
    >
      <h2 i18n class="font-bold text-ink-primary">โหมดพักร้าน</h2>
      <p i18n class="text-sm text-ink-muted">
        ลูกค้ายังเห็นสินค้าแต่สั่งซื้อไม่ได้จนกว่าร้านจะเปิด ส่วนคำสั่งซื้อที่ชำระเงินแล้วยังต้องจัดส่งตามกำหนด
      </p>
      <app-shop-holiday [holiday]="holiday()" />
      <div class="grid gap-4 sm:grid-cols-2">
        <label class="block text-sm font-medium">
          <ng-container i18n>หยุดตั้งแต่วันที่ </ng-container>
          <input
            #from
            type="date"
            class="field-input mt-1"
            required
            [value]="holiday()?.closedFrom ?? today"
          />
        </label>
        <label class="block text-sm font-medium">
          <ng-container i18n>เปิดอีกครั้งวันที่ </ng-container>
          <input
            #until
            type="date"
            class="field-input mt-1"
            required
            [min]="today"
            [value]="holiday()?.opensOn ?? ''"
          />
        </label>
      </div>
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }
      <div class="flex flex-wrap gap-2">
        <app-shop-button i18n type="submit" [disabled]="saving()">บันทึกวันหยุด</app-shop-button>
        @if (holiday()) {
          <app-shop-button variant="secondary" [disabled]="saving()" (pressed)="cancel()">
            @if (closed()) {
              <ng-container i18n>เปิดร้านตอนนี้</ng-container>
            } @else {
              <ng-container i18n>ยกเลิกวันหยุด</ng-container>
            }
          </app-shop-button>
        }
      </div>
    </form>
  `,
})
export class ShopHolidayFormComponent {
  private readonly api = inject(SellerApi);

  readonly holiday = input.required<ShopHoliday | null>();
  readonly changed = output<Shop>();
  readonly closed = computed(() => this.holiday()?.closed ?? false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly today = toDateTimeInput(new Date().toISOString()).slice(0, 10);

  plan(closedFrom: string, opensOn: string): Promise<void> {
    return this.save(() => this.api.planHoliday(closedFrom, opensOn));
  }

  cancel(): Promise<void> {
    return this.save(() => this.api.cancelHoliday());
  }

  private async save(action: () => Promise<Shop>): Promise<void> {
    this.error.set('');
    this.saving.set(true);
    try {
      this.changed.emit(await action());
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.saving.set(false);
    }
  }
}
