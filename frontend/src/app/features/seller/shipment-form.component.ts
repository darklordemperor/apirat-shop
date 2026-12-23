import { ChangeDetectionStrategy, Component, input, linkedSignal, output } from '@angular/core';
import { Carrier, Shipment } from '../../core/api/api.models';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { CARRIER_LABELS } from '../checkout/order-status';

/** Asks a seller how a parcel was sent. Given a shipment, it corrects that one. */
@Component({
  selector: 'app-shipment-form',
  imports: [OnlyCharactersDirective, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block w-full' },
  template: `
    <form class="flex flex-wrap items-end gap-2" (submit)="$event.preventDefault(); submit()">
      <label class="text-xs font-medium">
        บริษัทขนส่ง
        <select class="field-select mt-1" (change)="carrier.set($any($event.target).value)">
          @for (option of carriers; track option) {
            <option [value]="option" [selected]="option === carrier()">{{ labels[option] }}</option>
          }
        </select>
      </label>
      @if (carrier() !== 'SHOP') {
        <label class="min-w-0 flex-1 basis-48 text-xs font-medium">
          เลขพัสดุ
          <input
            class="field-input mt-1 font-mono uppercase"
            appOnly="tracking"
            required
            minlength="6"
            maxlength="30"
            pattern="[A-Za-z0-9\\-]+"
            autocomplete="off"
            placeholder="เช่น TH0123456789A"
            [value]="trackingNumber()"
            (input)="trackingNumber.set($any($event.target).value)"
          />
        </label>
      }
      <app-shop-button type="submit" [disabled]="busy()">
        {{ shipment() ? 'บันทึกเลขพัสดุ' : 'ยืนยันว่าจัดส่งแล้ว' }}
      </app-shop-button>
      <ng-content />
    </form>
  `,
})
export class ShipmentFormComponent {
  readonly shipment = input<Shipment | null>(null);
  readonly busy = input(false);
  readonly confirmed = output<Shipment>();

  readonly labels = CARRIER_LABELS;
  readonly carriers = Object.keys(CARRIER_LABELS) as Carrier[];
  readonly carrier = linkedSignal<Carrier>(() => this.shipment()?.carrier ?? 'THAILAND_POST');
  readonly trackingNumber = linkedSignal(() => this.shipment()?.trackingNumber ?? '');

  protected submit(): void {
    const carrier = this.carrier();
    this.confirmed.emit({
      carrier,
      trackingNumber: carrier === 'SHOP' ? null : this.trackingNumber().trim(),
    });
  }
}
