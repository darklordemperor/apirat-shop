import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Carrier, ShippingOption, Shop } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { CARRIER_LABELS, deliveryName } from '../checkout/order-status';

const FEES = [
  { key: 'baseFee', label: $localize`กรุงเทพฯ และปริมณฑล กก. แรก` },
  { key: 'upcountryExtra', label: $localize`ต่างจังหวัด เพิ่ม` },
  { key: 'remoteExtra', label: $localize`เกาะและพื้นที่ห่างไกล เพิ่ม` },
  { key: 'extraKgFee', label: $localize`กก. ถัดไป กก. ละ` },
] as const;

/** Which carriers customers can choose, and what each of them costs. */
@Component({
  selector: 'app-shipping-settings-page',
  imports: [OnlyCharactersDirective, RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="max-w-3xl space-y-4 text-sm">
      <h1 i18n class="text-xl font-bold text-ink-primary">การจัดส่ง</h1>
      <p i18n class="text-ink-muted">
        ลูกค้าเลือกขนส่งได้ตอนสั่งซื้อ ระบบคิดค่าส่งจากรหัสไปรษณีย์และน้ำหนักรวมของสินค้า
        <a routerLink="/seller" class="font-medium text-brand-primary hover:underline">
          ใส่น้ำหนักได้ที่หน้าแก้ไขสินค้า
        </a>
      </p>
      @if (shop.error()) {
        <p class="panel text-danger" role="alert">{{ message(shop.error()) }}</p>
      } @else if (!shop.hasValue()) {
        <app-skeleton class="panel" shape="form" [count]="3" />
      } @else {
        <form class="space-y-4" (submit)="$event.preventDefault(); save(free.valueAsNumber)">
          @for (option of options(); track option.carrier) {
            <fieldset class="panel space-y-3" data-testid="shipping-option">
              <legend class="sr-only">{{ name(option.carrier) }}</legend>
              <div class="flex flex-wrap items-center gap-3">
                <select
                  class="field-select w-auto"
                  aria-label="บริษัทขนส่ง"
                  i18n-aria-label
                  (change)="edit($index, { carrier: $any($event.target).value })"
                >
                  <option [value]="option.carrier" selected>{{ name(option.carrier) }}</option>
                  @for (carrier of unused(); track carrier) {
                    <option [value]="carrier">{{ name(carrier) }}</option>
                  }
                </select>
                @if ($first) {
                  <span
                    i18n
                    class="rounded-full bg-brand-accent px-2 py-0.5 text-xs font-medium text-brand-primary"
                  >
                    ค่าเริ่มต้น
                  </span>
                } @else {
                  <button
                    i18n
                    type="button"
                    class="font-medium text-brand-primary hover:underline"
                    (click)="makeUsual($index)"
                  >
                    ตั้งเป็นค่าเริ่มต้น
                  </button>
                  <button
                    i18n
                    type="button"
                    class="font-medium text-danger hover:underline"
                    (click)="remove($index)"
                  >
                    ลบ
                  </button>
                }
              </div>
              <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
                @for (fee of fees; track fee.key) {
                  <label class="flex flex-col justify-between text-xs font-medium">
                    <ng-container i18n>{{ fee.label }} (บาท) </ng-container>
                    <input
                      appOnly="decimal"
                      class="field-input mt-1"
                      type="number"
                      min="0"
                      max="999999.99"
                      step="0.01"
                      required
                      [value]="option[fee.key]"
                      (change)="setFee($index, fee.key, $any($event.target).valueAsNumber)"
                    />
                  </label>
                }
              </div>
            </fieldset>
          }
          @if (unused().length > 0) {
            <app-shop-button i18n class="block" variant="secondary" (pressed)="add()"
              >+ เพิ่มขนส่ง</app-shop-button
            >
          }
          <label class="panel block font-medium">
            <ng-container i18n>ส่งฟรีเมื่อซื้อครบ (บาท) </ng-container>
            <input
              #free
              appOnly="decimal"
              class="field-input mt-1 max-w-48"
              type="number"
              min="0.01"
              max="999999999.99"
              step="0.01"
              placeholder="ไม่มี"
              i18n-placeholder
              [value]="shop.value().freeShippingFrom ?? ''"
            />
            <span i18n class="mt-1 block text-xs font-normal text-ink-muted">
              ใช้กับขนส่งค่าเริ่มต้นเท่านั้น ถ้าลูกค้าเลือกแบบอื่นจะจ่ายค่าส่งตามปกติ
            </span>
          </label>
          @if (notice()) {
            <p class="font-medium text-brand-primary" role="status">{{ notice() }}</p>
          }
          @if (error()) {
            <p class="text-danger" role="alert">{{ error() }}</p>
          }
          <app-shop-button i18n type="submit" [disabled]="saving()">บันทึก</app-shop-button>
        </form>
      }
    </section>
  `,
})
export class ShippingSettingsPageComponent {
  private readonly api = inject(SellerApi);

  readonly shop = httpResource<Shop>(() => '/api/v1/seller/shop');
  readonly options = linkedSignal<readonly ShippingOption[]>(() =>
    this.shop.hasValue() ? this.shop.value().shippingOptions : [],
  );
  readonly saving = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly fees = FEES;
  readonly name = deliveryName;
  readonly message = problemMessage;

  unused(): readonly Carrier[] {
    return (Object.keys(CARRIER_LABELS) as Carrier[]).filter((carrier) =>
      this.options().every((option) => option.carrier !== carrier),
    );
  }

  edit(index: number, change: Partial<ShippingOption>): void {
    this.options.update((options) =>
      options.map((option, i) => (i === index ? { ...option, ...change } : option)),
    );
  }

  setFee(index: number, fee: (typeof FEES)[number]['key'], amount: number): void {
    this.edit(index, { [fee]: amount });
  }

  /** Starts with the fees of the last one, which are rarely far off. */
  add(): void {
    this.options.update((options) => [
      ...options,
      { ...options.at(-1)!, carrier: this.unused()[0] },
    ]);
  }

  remove(index: number): void {
    this.options.update((options) => options.filter((_, i) => i !== index));
  }

  makeUsual(index: number): void {
    this.options.update((options) => [options[index], ...options.filter((_, i) => i !== index)]);
  }

  /** An empty field is NaN: never for free. */
  async save(freeFrom: number): Promise<void> {
    this.notice.set('');
    this.error.set('');
    this.saving.set(true);
    try {
      this.shop.set(
        await this.api.updateShipping(this.options(), Number.isNaN(freeFrom) ? null : freeFrom),
      );
      this.notice.set($localize`บันทึกการจัดส่งแล้ว`);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.saving.set(false);
    }
  }
}
