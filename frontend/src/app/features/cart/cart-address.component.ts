import { ChangeDetectionStrategy, Component, input, model, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SavedAddress } from '../../core/api/api.models';
import { formatPhone } from '../../shared/phone-number';
import { AddressFieldsComponent, AddressForm } from '../account/address-fields.component';

/** Where the order goes: to a saved address, or to one that is typed here. */
@Component({
  selector: 'app-cart-address',
  imports: [AddressFieldsComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    @if (saved().length > 0) {
      <fieldset class="space-y-2">
        <legend i18n class="sr-only">เลือกที่อยู่</legend>
        @for (item of saved(); track item.id) {
          <label class="flex items-start gap-2" data-testid="address-choice">
            <input
              type="radio"
              name="saved-address"
              class="mt-1 accent-brand-primary"
              [checked]="chosen()?.id === item.id"
              (change)="idChosen.emit(item.id)"
            />
            <span class="min-w-0">
              <span class="font-medium">{{ item.recipientName }}</span>
              <span class="text-ink-muted"> · {{ phone(item.phone) }}</span>
              <span class="block break-words text-ink-muted"
                >{{ item.address }} {{ item.postalCode }}</span
              >
            </span>
          </label>
        }
        <label class="flex items-start gap-2">
          <input
            type="radio"
            name="saved-address"
            class="mt-1 accent-brand-primary"
            [checked]="!chosen()"
            (change)="idChosen.emit('')"
          />
          <ng-container i18n>ส่งไปที่อยู่อื่น</ng-container>
        </label>
      </fieldset>
    }
    @if (chosen()?.postalCode === null) {
      <p i18n class="text-danger" role="alert">
        ที่อยู่นี้ยังไม่มีรหัสไปรษณีย์ ซึ่งใช้คิดค่าจัดส่ง
        <a routerLink="/account/addresses" class="font-semibold underline">เพิ่มรหัสไปรษณีย์</a>
      </p>
    }
    @if (!chosen()) {
      <app-address-fields [form]="form()" />
      @if (canSave()) {
        <label class="flex items-center gap-2">
          <input
            type="checkbox"
            class="accent-brand-primary"
            [checked]="save()"
            (change)="save.set(!save())"
          />
          <ng-container i18n>บันทึกที่อยู่นี้ไว้ใช้ครั้งต่อไป</ng-container>
        </label>
      }
    }
  `,
})
export class CartAddressComponent {
  readonly form = input.required<AddressForm>();
  readonly saved = input.required<readonly SavedAddress[]>();
  /** Undefined for one that is typed. */
  readonly chosen = input.required<SavedAddress | undefined>();
  readonly canSave = input.required<boolean>();
  /** Whether to keep the typed one for the next time. */
  readonly save = model.required<boolean>();
  /** Empty for one that is typed. */
  readonly idChosen = output<string>();

  readonly phone = formatPhone;
}
