import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { THAI_PHONE } from '../../shared/phone-number';
import { PhoneInputComponent } from '../../shared/ui/phone-input.component';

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
  });
}

export type AddressForm = ReturnType<typeof addressForm>;

/** The fields of a delivery address, in the cart and in the address book. */
@Component({
  selector: 'app-address-fields',
  imports: [PhoneInputComponent, ReactiveFormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    <ng-container [formGroup]="form()">
      <label class="block font-medium">
        ชื่อผู้รับ
        <input
          class="field-input mt-1"
          autocomplete="name"
          maxlength="100"
          placeholder="เช่น สมชาย ใจดี"
          formControlName="recipientName"
        />
        @if (invalid('recipientName')) {
          <span class="field-error">กรอกชื่อผู้รับ</span>
        }
      </label>
      <label class="block font-medium">
        เบอร์โทรศัพท์
        <app-phone-input class="mt-1" formControlName="phone" />
        @if (invalid('phone')) {
          <span class="field-error">เบอร์มือถือ 9 หลัก หรือเบอร์บ้าน 8 หลัก ต่อจาก +66</span>
        }
      </label>
      <label class="block font-medium">
        ที่อยู่
        <textarea
          class="field-input mt-1"
          rows="3"
          autocomplete="street-address"
          maxlength="500"
          placeholder="บ้านเลขที่ ถนน แขวง/ตำบล เขต/อำเภอ จังหวัด รหัสไปรษณีย์"
          formControlName="address"
        ></textarea>
        @if (invalid('address')) {
          <span class="field-error">กรอกที่อยู่จัดส่ง</span>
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
