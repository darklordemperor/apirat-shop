import { HttpErrorResponse, httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Shop } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { ShopHolidayFormComponent } from './shop-holiday-form.component';

@Component({
  selector: 'app-shop-settings-page',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    ShopButtonComponent,
    ShopHolidayFormComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="max-w-xl space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">ข้อมูลร้าน</h1>
      @if (hasNoShop()) {
        <p i18n class="panel text-sm">
          บัญชีนี้ยังไม่มีร้านค้า
          <a routerLink="/sell" class="font-semibold text-brand-primary hover:underline">
            สมัครเปิดร้าน →
          </a>
        </p>
      } @else if (shop.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(shop.error()) }}</p>
      } @else if (shop.hasValue()) {
        <form class="panel space-y-4" [formGroup]="form" (ngSubmit)="save()">
          <label class="block text-sm font-medium">
            <ng-container i18n>ชื่อร้าน </ng-container>
            <input
              class="field-input mt-1 read-only:text-ink-muted"
              formControlName="name"
              maxlength="100"
              [readOnly]="shop.value().mall"
            />
            @if (invalid('name')) {
              <span i18n class="field-error">กรอกชื่อร้าน</span>
            }
            @if (shop.value().mall) {
              <span i18n class="mt-1 block text-xs font-normal text-ink-muted">
                ร้านใน Apirat Mall เปลี่ยนชื่อไม่ได้ เพราะตราสัญลักษณ์รับรองชื่อนี้ไว้
              </span>
            }
          </label>
          <label class="block text-sm font-medium">
            <ng-container i18n>รายละเอียดร้าน </ng-container>
            <textarea
              class="field-input mt-1"
              rows="5"
              formControlName="description"
              maxlength="1000"
            ></textarea>
            @if (invalid('description')) {
              <span i18n class="field-error">กรอกรายละเอียดร้าน</span>
            }
          </label>
          <p i18n class="text-xs text-ink-muted">ลูกค้าเห็นข้อมูลใหม่ทันที ส่วนคำสั่งซื้อเดิมยังแสดงชื่อร้านตอนที่สั่ง</p>
          @if (notice()) {
            <p class="text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
          }
          @if (error()) {
            <p class="text-sm text-danger" role="alert">{{ error() }}</p>
          }
          <div class="flex flex-wrap items-center gap-4">
            <app-shop-button i18n type="submit" [disabled]="saving()">บันทึก</app-shop-button>
            <a
              i18n
              [routerLink]="['/shops', shop.value().id]"
              class="text-sm font-semibold text-brand-primary hover:underline"
            >
              ดูหน้าร้านที่ลูกค้าเห็น →
            </a>
          </div>
        </form>
        <app-shop-holiday-form [holiday]="shop.value().holiday" (changed)="shop.set($event)" />
      } @else {
        <app-skeleton class="panel" shape="form" [count]="2" />
      }
    </section>
  `,
})
export class ShopSettingsPageComponent {
  private readonly api = inject(SellerApi);

  readonly shop = httpResource<Shop>(() => '/api/v1/seller/shop');
  readonly hasNoShop = computed(() => {
    const error = this.shop.error();
    return error instanceof HttpErrorResponse && error.status === 404;
  });
  readonly saving = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;

  readonly form = new FormGroup({
    name: requiredText(),
    description: requiredText(),
  });

  constructor() {
    // Planning a holiday changes the shop too, but must not undo what the seller is typing here
    const saved = computed(
      () => {
        const shop = this.shop.hasValue() ? this.shop.value() : null;
        return shop && { name: shop.name, description: shop.description };
      },
      { equal: (a, b) => a?.name === b?.name && a?.description === b?.description },
    );
    effect(() => {
      const profile = saved();
      if (profile) {
        this.form.reset(profile);
      }
    });
  }

  invalid(name: keyof typeof this.form.controls): boolean {
    const control = this.form.controls[name];
    return control.touched && control.invalid;
  }

  async save(): Promise<void> {
    this.notice.set('');
    this.error.set('');
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      return;
    }
    const { name, description } = this.form.getRawValue();
    this.saving.set(true);
    try {
      this.shop.set(await this.api.updateShopProfile(name, description));
      this.notice.set($localize`บันทึกข้อมูลร้านแล้ว`);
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
