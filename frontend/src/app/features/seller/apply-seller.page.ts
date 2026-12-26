import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SellerApplication } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { THAI_PHONE } from '../../shared/phone-number';
import { PhoneInputComponent } from '../../shared/ui/phone-input.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-apply-seller-page',
  imports: [
    PhoneInputComponent,
    ReactiveFormsModule,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-xl space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">เปิดร้านกับ Apirat Shop</h1>

      @if (application.isLoading()) {
        <app-skeleton class="panel" shape="form" [count]="4" />
      } @else if (application.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(application.error()) }}</p>
      } @else {
        @switch (status()) {
          @case ('PENDING') {
            <div class="panel" data-testid="application-pending">
              <h2 i18n class="font-bold">ใบสมัครอยู่ระหว่างตรวจสอบ</h2>
              <p i18n class="mt-1 text-sm text-ink-muted">
                ร้าน {{ application.value()?.shopName }} ส่งใบสมัครแล้ว กรุณารอผู้ดูแลระบบอนุมัติ
              </p>
            </div>
          }
          @case ('APPROVED') {
            <div class="panel" data-testid="application-approved">
              <h2 i18n class="font-bold">ร้าน {{ application.value()?.shopName }} ได้รับอนุมัติแล้ว</h2>
              @if (auth.isSeller()) {
                <a
                  i18n
                  routerLink="/seller"
                  class="mt-2 inline-block text-sm font-semibold text-brand-primary hover:underline"
                >
                  ไปที่ Seller Center →
                </a>
              } @else {
                <p i18n class="mt-1 mb-3 text-sm text-ink-muted">
                  ออกจากระบบแล้วเข้าสู่ระบบใหม่หนึ่งครั้งเพื่อเริ่มใช้สิทธิ์ผู้ขาย
                </p>
                <app-shop-button i18n (pressed)="auth.logout()">ออกจากระบบ</app-shop-button>
              }
            </div>
          }
          @default {
            @if (status() === 'REJECTED') {
              <div class="panel text-sm" role="status" data-testid="application-rejected">
                <h2 i18n class="font-bold text-danger">ใบสมัครก่อนหน้าไม่ผ่านการอนุมัติ</h2>
                <p i18n class="mt-1 text-ink-muted">
                  เหตุผล: {{ application.value()?.rejectionReason }} — แก้ไขแล้วสมัครใหม่ได้
                </p>
              </div>
            }
            <form class="panel space-y-4" [formGroup]="form" (ngSubmit)="submit()">
              <label class="block text-sm font-medium">
                <ng-container i18n>ชื่อร้าน </ng-container>
                <input
                  class="field-input mt-1"
                  formControlName="shopName"
                  maxlength="100"
                  placeholder="เช่น บ้านเซรามิก"
                  i18n-placeholder
                />
                @if (invalid('shopName')) {
                  <span i18n class="field-error">กรอกชื่อร้าน</span>
                }
              </label>
              <label class="block text-sm font-medium">
                <ng-container i18n>รายละเอียดร้าน </ng-container>
                <textarea
                  class="field-input mt-1"
                  rows="3"
                  formControlName="description"
                  maxlength="1000"
                  placeholder="ร้านขายอะไร และเด่นเรื่องอะไร"
                  i18n-placeholder
                ></textarea>
                @if (invalid('description')) {
                  <span i18n class="field-error">กรอกรายละเอียดร้าน</span>
                }
              </label>
              <label class="block text-sm font-medium">
                <ng-container i18n>เบอร์โทรศัพท์ </ng-container>
                <app-phone-input class="mt-1" formControlName="phone" />
                @if (invalid('phone')) {
                  <span i18n class="field-error">เบอร์มือถือ 9 หลัก หรือเบอร์บ้าน 8 หลัก ต่อจาก +66</span>
                }
              </label>
              <label class="block text-sm font-medium">
                <ng-container i18n>ที่อยู่รับสินค้า </ng-container>
                <textarea
                  class="field-input mt-1"
                  rows="3"
                  formControlName="pickupAddress"
                  maxlength="500"
                  placeholder="บ้านเลขที่ ถนน แขวง/ตำบล เขต/อำเภอ จังหวัด รหัสไปรษณีย์"
                  i18n-placeholder
                ></textarea>
                @if (invalid('pickupAddress')) {
                  <span i18n class="field-error">กรอกที่อยู่รับสินค้า</span>
                }
              </label>
              @if (error()) {
                <p class="text-sm text-danger" role="alert">{{ error() }}</p>
              }
              <app-shop-button i18n type="submit" [disabled]="saving()">ส่งใบสมัคร</app-shop-button>
            </form>
          }
        }
      }
    </section>
  `,
})
export class ApplySellerPageComponent {
  readonly auth = inject(AuthStore);
  private readonly api = inject(ShopApi);

  /** The API answers 204 (null body) when the user never applied. */
  readonly application = httpResource<SellerApplication | null>(
    () => '/api/v1/seller-applications/me',
  );
  readonly status = computed(() =>
    this.application.hasValue() ? this.application.value()?.status : undefined,
  );
  readonly saving = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  readonly form = new FormGroup({
    shopName: requiredText(),
    description: requiredText(),
    phone: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(THAI_PHONE)],
    }),
    pickupAddress: requiredText(),
  });

  invalid(name: keyof typeof this.form.controls): boolean {
    const control = this.form.controls[name];
    return control.touched && control.invalid;
  }

  async submit(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set($localize`กรุณากรอกข้อมูลให้ครบถ้วนและถูกต้อง`);
      return;
    }
    this.saving.set(true);
    this.error.set('');
    try {
      await this.api.applyAsSeller(this.form.getRawValue());
      this.application.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.saving.set(false);
    }
  }
}

function requiredText(): FormControl<string> {
  return new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.pattern(/\S/)],
  });
}
