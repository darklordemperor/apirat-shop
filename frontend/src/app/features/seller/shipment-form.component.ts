import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  linkedSignal,
  output,
} from '@angular/core';
import { Carrier, NewShipment } from '../../core/api/api.models';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { CARRIER_LABELS } from '../checkout/order-status';

/** Asks how a parcel was sent. Given a shipment, it corrects that one. */
@Component({
  selector: 'app-shipment-form',
  imports: [OnlyCharactersDirective, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block w-full' },
  template: `
    <form class="flex flex-wrap items-end gap-2" (submit)="$event.preventDefault(); submit()">
      <label class="text-xs font-medium">
        <ng-container i18n>บริษัทขนส่ง </ng-container>
        <select
          class="field-select mt-1"
          [disabled]="fixed() !== null"
          (change)="carrier.set($any($event.target).value)"
        >
          @for (option of carriers(); track option) {
            <option [value]="option" [selected]="option === carrier()">{{ labels[option] }}</option>
          }
        </select>
      </label>
      @if (carrier() !== 'SHOP') {
        <label class="min-w-0 flex-1 basis-48 text-xs font-medium">
          <ng-container i18n>เลขพัสดุ </ng-container>
          <input
            class="field-input mt-1 font-mono uppercase"
            appOnly="tracking"
            required
            minlength="6"
            maxlength="30"
            pattern="[A-Za-z0-9\\-]+"
            autocomplete="off"
            placeholder="เช่น TH0123456789A"
            i18n-placeholder
            [value]="trackingNumber()"
            (input)="trackingNumber.set($any($event.target).value)"
          />
        </label>
      }
      <app-shop-button type="submit" [disabled]="busy()">
        @if (shipment()) {
          <ng-container i18n>บันทึกเลขพัสดุ</ng-container>
        } @else if (returning()) {
          <ng-container i18n>แจ้งเลขพัสดุ</ng-container>
        } @else {
          <ng-container i18n>ยืนยันว่าจัดส่งแล้ว</ng-container>
        }
      </app-shop-button>
      <ng-content />
    </form>
  `,
})
export class ShipmentFormComponent {
  readonly shipment = input<NewShipment | null>(null);
  /** What the customer paid for. */
  readonly chosen = input<Carrier | null>(null);
  /** For the customer, who sends units back to the shop. */
  readonly returning = input(false);
  readonly busy = input(false);
  readonly confirmed = output<NewShipment>();

  readonly labels = CARRIER_LABELS;
  readonly carriers = computed(() =>
    (Object.keys(CARRIER_LABELS) as Carrier[]).filter(
      (carrier) => carrier !== 'SHOP' || !this.returning(),
    ),
  );
  protected readonly fixed = computed(() => (this.chosen() === 'OTHER' ? null : this.chosen()));
  readonly carrier = linkedSignal<Carrier>(
    () => this.fixed() ?? this.shipment()?.carrier ?? 'THAILAND_POST',
  );

  readonly trackingNumber = linkedSignal(() => this.shipment()?.trackingNumber ?? '');

  protected submit(): void {
    const carrier = this.carrier();
    this.confirmed.emit({
      carrier,
      trackingNumber: carrier === 'SHOP' ? null : this.trackingNumber().trim(),
    });
  }
}
