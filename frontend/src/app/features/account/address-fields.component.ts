import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { THAI_PHONE } from '../../shared/phone-number';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { PhoneInputComponent } from '../../shared/ui/phone-input.component';

export const THAI_POSTAL_CODE = /^[1-9]\d{4}$/;

/** The services check the same. */
export function addressForm() {
  const text = (pattern: RegExp) =>
    new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(pattern)],
    });
  return new FormGroup({
    recipientName: text(/\p{L}/u),
    phone: text(THAI_PHONE),
    address: text(/\S/),
    postalCode: text(THAI_POSTAL_CODE),
  });
}

export type AddressForm = ReturnType<typeof addressForm>;

/** The fields of a delivery address, in the cart and in the address book. */
@Component({
  selector: 'app-address-fields',
  imports: [OnlyCharactersDirective, PhoneInputComponent, ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    <ng-container [formGroup]="form()">
      <label class="block font-medium">
        <ng-container i18n>ชื่อผู้รับ </ng-container>
        <input
          class="field-input mt-1"
          autocomplete="name"
          maxlength="100"
          placeholder="เช่น สมชาย ใจดี"
          i18n-placeholder
          formControlName="recipientName"
        />
        @if (invalid('recipientName')) {
          <span i18n class="field-error">กรอกชื่อผู้รับ</span>
        }
      </label>
      <label class="block font-medium">
        <ng-container i18n>เบอร์โทรศัพท์ </ng-container>
        <app-phone-input class="mt-1" formControlName="phone" />
        @if (invalid('phone')) {
          <span i18n class="field-error">เบอร์มือถือ 9 หลัก หรือเบอร์บ้าน 8 หลัก ต่อจาก +66</span>
        }
      </label>
      <label class="block font-medium">
        <ng-container i18n>ที่อยู่ </ng-container>
        <textarea
          class="field-input mt-1"
          rows="3"
          autocomplete="street-address"
          maxlength="500"
          placeholder="บ้านเลขที่ ถนน แขวง/ตำบล เขต/อำเภอ จังหวัด"
          i18n-placeholder
          formControlName="address"
        ></textarea>
        @if (invalid('address')) {
          <span i18n class="field-error">กรอกที่อยู่จัดส่ง</span>
        }
      </label>
      <label class="block font-medium">
        <ng-container i18n>รหัสไปรษณีย์ </ng-container>
        <input
          appOnly="digits"
          class="field-input mt-1 w-32"
          inputmode="numeric"
          autocomplete="postal-code"
          maxlength="5"
          placeholder="10110"
          formControlName="postalCode"
        />
        @if (invalid('postalCode')) {
          <span i18n class="field-error">กรอกรหัสไปรษณีย์ 5 หลัก</span>
        }
      </label>
    </ng-container>
  `,
})
export class AddressFieldsComponent {
  readonly form = input.required<AddressForm>();

  invalid(name: keyof AddressForm['controls']): boolean {
    const control = this.form().controls[name];
    return control.touched && control.invalid;
  }
}
