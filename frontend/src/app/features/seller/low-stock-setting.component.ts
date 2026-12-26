import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  linkedSignal,
  signal,
} from '@angular/core';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

const USUAL = 5;

/** From how many units on the shop hears that a product is almost sold out. */
@Component({
  selector: 'app-low-stock-setting',
  imports: [OnlyCharactersDirective, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    @if (setting.hasValue()) {
      <form
        class="panel flex flex-wrap items-end gap-3 text-sm"
        (submit)="$event.preventDefault(); save(units.valueAsNumber)"
      >
        <label class="flex items-center gap-2 py-2 font-medium">
          <input type="checkbox" [checked]="wanted()" (change)="wanted.set(on.checked)" #on />
          <ng-container i18n>แจ้งเตือนเมื่อสต็อกใกล้หมด</ng-container>
        </label>
        <label class="font-medium" [class.invisible]="!wanted()">
          <ng-container i18n>เมื่อแบบใดเหลือไม่เกิน (ชิ้น) </ng-container>
          <input
            #units
            appOnly="digits"
            type="number"
            class="field-input mt-1 w-28"
            min="0"
            max="10000"
            step="1"
            [required]="wanted()"
            [disabled]="!wanted()"
            [value]="setting.value().units ?? usual"
          />
        </label>
        <app-shop-button i18n type="submit" variant="secondary" [disabled]="busy()">
          บันทึกการแจ้งเตือน
        </app-shop-button>
        @if (notice()) {
          <p class="w-full font-medium text-brand-primary" role="status">{{ notice() }}</p>
        }
        @if (error()) {
          <p class="w-full text-danger" role="alert">{{ error() }}</p>
        }
      </form>
    }
  `,
})
export class LowStockSettingComponent {
  readonly productId = input.required<string>();

  private readonly api = inject(SellerApi);
  readonly usual = USUAL;
  readonly setting = httpResource<{ readonly units: number | null }>(
    () => `/api/v1/seller/inventory/low-stock/${this.productId()}`,
  );
  readonly wanted = linkedSignal(
    () => !this.setting.hasValue() || this.setting.value().units !== null,
  );
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');

  async save(units: number): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await this.api.setLowStockWarning(this.productId(), this.wanted() ? units : null);
      this.notice.set($localize`บันทึกการแจ้งเตือนแล้ว`);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
