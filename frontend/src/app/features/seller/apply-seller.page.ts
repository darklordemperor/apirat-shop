import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { SellerApplication } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

@Component({
  selector: 'app-apply-seller-page',
  imports: [ReactiveFormsModule, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-xl space-y-4">
      <h1 class="text-xl font-bold text-ink-primary">เปิดร้านกับ Apirat Shop</h1>

      @if (application.isLoading()) {
        <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
      } @else if (application.error()) {
        <p class="panel text-sm text-brand-pink" role="alert">{{ message(application.error()) }}</p>
      } @else {
        @switch (status()) {
          @case ('PENDING') {
            <div class="panel" data-testid="application-pending">
              <h2 class="font-bold">ใบสมัครอยู่ระหว่างตรวจสอบ</h2>
              <p class="mt-1 text-sm text-ink-muted">
                ร้าน {{ application.value()?.shopName }} ส่งใบสมัครแล้ว กรุณารอผู้ดูแลระบบอนุมัติ
              </p>
            </div>
          }
          @case ('APPROVED') {
            <div class="panel" data-testid="application-approved">
              <h2 class="font-bold">ร้าน {{ application.value()?.shopName }} ได้รับอนุมัติแล้ว</h2>
              @if (auth.isSeller()) {
                <a
                  routerLink="/seller"
                  class="mt-2 inline-block text-sm font-semibold text-brand-violet hover:underline"
                >
                  ไปที่ Seller Center →
                </a>
              } @else {
                <p class="mt-1 mb-3 text-sm text-ink-muted">
                  ออกจากระบบแล้วเข้าสู่ระบบใหม่หนึ่งครั้งเพื่อเริ่มใช้สิทธิ์ผู้ขาย
                </p>
                <app-shop-button (pressed)="auth.logout()">ออกจากระบบ</app-shop-button>
              }
            </div>
          }
          @default {
            @if (status() === 'REJECTED') {
              <div class="panel text-sm" role="status" data-testid="application-rejected">
                <h2 class="font-bold text-brand-pink">ใบสมัครก่อนหน้าไม่ผ่านการอนุมัติ</h2>
                <p class="mt-1 text-ink-muted">
                  เหตุผล: {{ application.value()?.rejectionReason }} — แก้ไขแล้วสมัครใหม่ได้
                </p>
              </div>
            }
            <form class="panel space-y-4" [formGroup]="form" (ngSubmit)="submit()">
              <label class="block text-sm font-medium">
                ชื่อร้าน
                <input class="field-input mt-1" formControlName="shopName" maxlength="100" />
              </label>
              <label class="block text-sm font-medium">
                รายละเอียดร้าน
                <textarea
                  class="field-input mt-1"
                  rows="3"
                  formControlName="description"
                  maxlength="1000"
                ></textarea>
              </label>
              <label class="block text-sm font-medium">
                เบอร์โทรศัพท์
                <input
                  class="field-input mt-1"
                  type="tel"
                  autocomplete="tel"
                  formControlName="phone"
                />
              </label>
              @if (form.controls.phone.touched && form.controls.phone.invalid) {
                <p class="text-xs text-brand-pink">กรอกเบอร์โทร 9–19 หลัก เช่น 081-234-5678</p>
              }
              <label class="block text-sm font-medium">
                ที่อยู่รับสินค้า
                <textarea
                  class="field-input mt-1"
                  rows="3"
                  formControlName="pickupAddress"
                  maxlength="500"
                ></textarea>
              </label>
              @if (error()) {
                <p class="text-sm text-brand-pink" role="alert">{{ error() }}</p>
              }
              <app-shop-button type="submit" [disabled]="saving()">ส่งใบสมัคร</app-shop-button>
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
      validators: [Validators.required, Validators.pattern(/^\+?[0-9][0-9 -]{7,18}$/)],
    }),
    pickupAddress: requiredText(),
  });

  async submit(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set('กรุณากรอกข้อมูลให้ครบถ้วนและถูกต้อง');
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
