import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { CouponType, DiscountKind, ManagedCoupon, MemberTier } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { describeCoupon } from './coupon-text';
import { LOCALE } from '../../core/language';

/** At most 10 digits and 2 decimals, like the service accepts. */
const MONEY = Validators.pattern(/^\d{1,10}(\.\d{1,2})?$/);

function inFuture(control: AbstractControl<string>): ValidationErrors | null {
  return new Date(control.value) > new Date() ? null : { past: true };
}

function percentUpTo100(form: AbstractControl): ValidationErrors | null {
  const { discountKind, discountValue } = form.value;
  return discountKind === 'PERCENT' && discountValue > 100 ? { percent: true } : null;
}

function startsBeforeItExpires(form: AbstractControl): ValidationErrors | null {
  const { startsAt, expiresAt } = form.value;
  return startsAt && expiresAt && new Date(startsAt) >= new Date(expiresAt)
    ? { period: true }
    : null;
}

/** Coupons of the platform or of the seller's shop, depending on the `issuer` in the route data. */
@Component({
  selector: 'app-coupons-page',
  imports: [OnlyCharactersDirective, ReactiveFormsModule, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 class="text-xl font-bold text-ink-primary">
        @if (isAdmin) {
          <ng-container i18n>คูปองแพลตฟอร์ม</ng-container>
        } @else {
          <ng-container i18n>คูปองของร้าน</ng-container>
        }
      </h1>

      <form class="panel space-y-4 text-sm" [formGroup]="form" (ngSubmit)="create()">
        <h2 i18n class="font-bold">สร้างคูปอง</h2>
        <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <label class="block font-medium">
            <ng-container i18n>รหัส (A–Z, 0–9 ความยาว 4–20) </ng-container>
            <input
              appOnly="code"
              class="field-input mt-1 uppercase placeholder:normal-case"
              maxlength="20"
              placeholder="เช่น SAVE50"
              i18n-placeholder
              formControlName="code"
            />
            @if (invalid('code')) {
              <span i18n class="field-error">ใช้ A–Z และ 0–9 รวม 4–20 ตัว</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>ส่วนลดสำหรับ </ng-container>
            <select class="field-select mt-1" formControlName="type">
              <option i18n value="PRODUCT">ค่าสินค้า</option>
              <option i18n value="SHIPPING">ค่าจัดส่ง</option>
            </select>
          </label>
          @if (isAdmin) {
            <label class="block font-medium">
              <ng-container i18n>ใช้ได้กับ </ng-container>
              <select class="field-select mt-1" formControlName="scope">
                <option i18n value="ALL">ทุกร้าน</option>
                <option i18n value="MALL">เฉพาะร้าน Apirat Mall</option>
              </select>
            </label>
            <label class="block font-medium">
              <ng-container i18n>ระดับสมาชิกขั้นต่ำ </ng-container>
              <select class="field-select mt-1" formControlName="minTier">
                <option i18n value="">ทุกคน</option>
                <option value="BRONZE">Bronze</option>
                <option value="SILVER">Silver</option>
                <option value="GOLD">Gold</option>
              </select>
            </label>
          }
          <label class="block font-medium">
            <ng-container i18n>รูปแบบ </ng-container>
            <select class="field-select mt-1" formControlName="discountKind">
              <option i18n value="FIXED">จำนวนเงิน (บาท)</option>
              <option i18n value="PERCENT">เปอร์เซ็นต์ (%)</option>
            </select>
          </label>
          <label class="block font-medium">
            <ng-container i18n>มูลค่าส่วนลด </ng-container>
            <input
              class="field-input mt-1"
              type="number"
              appOnly="decimal"
              min="0.01"
              step="0.01"
              formControlName="discountValue"
            />
            @if (invalid('discountValue')) {
              <span i18n class="field-error">มากกว่า 0 ทศนิยมไม่เกิน 2 ตำแหน่ง</span>
            } @else if (form.hasError('percent')) {
              <span i18n class="field-error">เปอร์เซ็นต์ต้องไม่เกิน 100</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>ลดสูงสุด (บาท, ไม่บังคับ) </ng-container>
            <input
              class="field-input mt-1"
              type="number"
              appOnly="decimal"
              min="0.01"
              step="0.01"
              formControlName="maxDiscount"
            />
            @if (invalid('maxDiscount')) {
              <span i18n class="field-error">มากกว่า 0 ทศนิยมไม่เกิน 2 ตำแหน่ง หรือเว้นว่าง</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>ยอดสินค้าขั้นต่ำ (บาท) </ng-container>
            <input
              class="field-input mt-1"
              type="number"
              appOnly="decimal"
              min="0"
              step="0.01"
              formControlName="minSpend"
            />
            @if (invalid('minSpend')) {
              <span i18n class="field-error">0 ขึ้นไป ทศนิยมไม่เกิน 2 ตำแหน่ง</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>จำนวนสิทธิ์ </ng-container>
            <input
              class="field-input mt-1"
              type="number"
              appOnly="digits"
              min="1"
              max="1000000"
              formControlName="usageLimit"
            />
            @if (invalid('usageLimit')) {
              <span i18n class="field-error">จำนวนเต็ม 1–1,000,000</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>ใช้ได้คนละกี่ครั้ง (ไม่บังคับ) </ng-container>
            <input
              class="field-input mt-1"
              type="number"
              appOnly="digits"
              min="1"
              max="1000000"
              placeholder="ไม่จำกัด"
              i18n-placeholder
              formControlName="perCustomerLimit"
            />
            @if (invalid('perCustomerLimit')) {
              <span i18n class="field-error">จำนวนเต็ม 1–1,000,000 หรือเว้นว่าง</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>เริ่มใช้ (ไม่บังคับ) </ng-container>
            <input class="field-input mt-1" type="datetime-local" formControlName="startsAt" />
            @if (form.hasError('period')) {
              <span i18n class="field-error">ต้องเริ่มก่อนเวลาหมดอายุ</span>
            } @else {
              <span i18n class="mt-1 block text-xs font-normal text-ink-muted"
                >เว้นว่าง = ใช้ได้ทันที</span
              >
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>หมดอายุ </ng-container>
            <input class="field-input mt-1" type="datetime-local" formControlName="expiresAt" />
            @if (invalid('expiresAt')) {
              <span i18n class="field-error">เลือกเวลาในอนาคต</span>
            }
          </label>
        </div>
        <p i18n class="text-xs text-ink-muted">เงื่อนไขแก้ไขไม่ได้หลังสร้าง แต่ปิดหรือเปิดใช้งานคูปองได้ตลอด</p>
        @if (error()) {
          <p class="text-danger" role="alert">{{ error() }}</p>
        }
        <app-shop-button i18n type="submit" [disabled]="busy()">สร้างคูปอง</app-shop-button>
      </form>

      @if (coupons.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(coupons.error()) }}</p>
      } @else if (coupons.hasValue()) {
        <ul class="space-y-3">
          @for (row of coupons.value(); track row.coupon.id) {
            <li
              class="panel flex flex-wrap items-center justify-between gap-3 text-sm"
              data-testid="managed-coupon"
            >
              <div>
                <p class="font-bold">{{ row.coupon.code }}</p>
                <p>{{ describe(row.coupon) }}</p>
                <p class="text-xs text-ink-muted">
                  <ng-container i18n
                    >ใช้แล้ว {{ row.usedCount }} / {{ row.usageLimit }} · หมดอายุ
                    {{ date(row.coupon.expiresAt) }}
                  </ng-container>
                  @if (notStarted(row)) {
                    · <span i18n class="font-semibold">เริ่มใช้ {{ date(row.coupon.startsAt!) }}</span>
                  }
                  @if (!row.active) {
                    · <span i18n class="font-semibold text-danger">ปิดใช้งาน</span>
                  }
                </p>
              </div>
              <app-shop-button variant="secondary" [disabled]="busy()" (pressed)="toggle(row)">
                @if (row.active) {
                  <ng-container i18n>ปิดใช้งาน</ng-container>
                } @else {
                  <ng-container i18n>เปิดใช้งาน</ng-container>
                }
              </app-shop-button>
            </li>
          } @empty {
            <li i18n class="panel text-center text-sm text-ink-muted">ยังไม่มีคูปอง</li>
          }
        </ul>
      } @else {
        <p i18n class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
      }
    </section>
  `,
})
export class CouponsPageComponent {
  private readonly api = inject(ShopApi);
  private readonly issuer = inject(ActivatedRoute).snapshot.data['issuer'] as 'admin' | 'seller';

  readonly isAdmin = this.issuer === 'admin';
  readonly coupons = httpResource<ManagedCoupon[]>(() => `/api/v1/${this.issuer}/coupons`);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly describe = describeCoupon;

  private readonly initialTerms = { minSpend: 0, usageLimit: 100 };
  readonly form = new FormGroup(
    {
      code: new FormControl('', {
        nonNullable: true,
        validators: [Validators.required, Validators.pattern(/^[A-Za-z0-9]{4,20}$/)],
      }),
      type: new FormControl<CouponType>('PRODUCT', { nonNullable: true }),
      scope: new FormControl<'ALL' | 'MALL'>('ALL', { nonNullable: true }),
      minTier: new FormControl<MemberTier | ''>('', { nonNullable: true }),
      discountKind: new FormControl<DiscountKind>('FIXED', { nonNullable: true }),
      discountValue: new FormControl<number | null>(null, [
        Validators.required,
        Validators.min(0.01),
        MONEY,
      ]),
      maxDiscount: new FormControl<number | null>(null, [Validators.min(0.01), MONEY]),
      minSpend: new FormControl<number | null>(this.initialTerms.minSpend, [
        Validators.required,
        Validators.min(0),
        MONEY,
      ]),
      usageLimit: new FormControl<number | null>(this.initialTerms.usageLimit, [
        Validators.required,
        Validators.min(1),
        Validators.max(1_000_000),
        Validators.pattern(/^\d+$/),
      ]),
      perCustomerLimit: new FormControl<number | null>(null, [
        Validators.min(1),
        Validators.max(1_000_000),
        Validators.pattern(/^\d+$/),
      ]),
      startsAt: new FormControl('', { nonNullable: true }),
      expiresAt: new FormControl('', { nonNullable: true, validators: inFuture }),
    },
    { validators: [percentUpTo100, startsBeforeItExpires] },
  );

  invalid(name: keyof typeof this.form.controls): boolean {
    const control = this.form.controls[name];
    return control.touched && control.invalid;
  }

  notStarted({ coupon }: ManagedCoupon): boolean {
    return coupon.startsAt !== null && new Date(coupon.startsAt) > new Date();
  }

  date(value: string): string {
    return new Date(value).toLocaleString(LOCALE, { dateStyle: 'medium', timeStyle: 'short' });
  }

  async create(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      this.error.set($localize`กรุณากรอกข้อมูลคูปองให้ครบและถูกต้อง`);
      return;
    }
    const { scope, minTier, discountValue, minSpend, usageLimit, startsAt, expiresAt, ...rest } =
      this.form.getRawValue();
    const terms = {
      ...rest,
      discountValue: discountValue!,
      minSpend: minSpend!,
      usageLimit: usageLimit!,
      startsAt: startsAt ? new Date(startsAt).toISOString() : null,
      expiresAt: new Date(expiresAt).toISOString(),
    };
    await this.run(async () => {
      await (this.isAdmin
        ? this.api.createPlatformCoupon(scope, minTier || null, terms)
        : this.api.createShopCoupon(terms));
      this.form.reset(this.initialTerms);
    });
  }

  async toggle(row: ManagedCoupon): Promise<void> {
    await this.run(() => this.api.setCouponActive(this.issuer, row.coupon.id, !row.active));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
      this.coupons.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
