import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { BundleKind, ManagedBundle, ProductCard, Shop } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { formatDateTime } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { inFuture, startsBeforeItExpires } from '../../shared/form-period';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { BundleProductsComponent } from './bundle-products.component';
import { describeBundle } from './bundle-text';

/** As in order-service. */
const MAX_PRODUCTS: Readonly<Record<BundleKind, number>> = { QUANTITY: 50, SET: 5 };
const MIN_SET = 2;
const INITIAL = { minQuantity: 2, percent: 10 };

/** Promotions of the shop for what is bought together. */
@Component({
  selector: 'app-bundles-page',
  imports: [
    BundleProductsComponent,
    OnlyCharactersDirective,
    ReactiveFormsModule,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">โปรโมชันของร้าน</h1>

      <form class="panel space-y-4 text-sm" [formGroup]="form" (ngSubmit)="create()">
        <h2 i18n class="font-bold">สร้างโปรโมชัน</h2>
        <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          <label class="block font-medium">
            <ng-container i18n>ชื่อที่ลูกค้าเห็น </ng-container>
            <input
              class="field-input mt-1"
              maxlength="60"
              placeholder="เช่น ซื้อคู่ถูกกว่า"
              i18n-placeholder
              formControlName="name"
            />
            @if (invalid('name')) {
              <span i18n class="field-error">กรอกชื่อโปรโมชัน</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>รูปแบบโปรโมชัน </ng-container>
            <select class="field-select mt-1" formControlName="kind">
              <option i18n value="QUANTITY">ซื้อครบจำนวน (ชิ้นไหนก็ได้)</option>
              <option i18n value="SET">ซื้อครบชุด (อย่างละ 1 ชิ้น)</option>
            </select>
          </label>
          @if (kind() === 'QUANTITY') {
            <label class="block font-medium">
              <ng-container i18n>ซื้อตั้งแต่กี่ชิ้น </ng-container>
              <input
                class="field-input mt-1"
                type="number"
                appOnly="digits"
                min="2"
                max="99"
                formControlName="minQuantity"
              />
              @if (invalid('minQuantity')) {
                <span i18n class="field-error">จำนวนเต็ม 2–99</span>
              }
            </label>
          }
          <label class="block font-medium">
            <ng-container i18n>ลดกี่เปอร์เซ็นต์ </ng-container>
            <input
              class="field-input mt-1"
              type="number"
              appOnly="digits"
              min="1"
              max="90"
              formControlName="percent"
            />
            @if (invalid('percent')) {
              <span i18n class="field-error">จำนวนเต็ม 1–90</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>เริ่มใช้ (ไม่บังคับ) </ng-container>
            <input class="field-input mt-1" type="datetime-local" formControlName="startsAt" />
            @if (form.hasError('period')) {
              <span i18n class="field-error">ต้องเริ่มก่อนเวลาหมดอายุ</span>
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
        <fieldset class="space-y-2">
          <legend class="font-medium">
            @if (kind() === 'SET') {
              <ng-container i18n>สินค้าในชุด 2–5 อย่าง</ng-container>
            } @else {
              <ng-container i18n>สินค้าที่ร่วมรายการ (ไม่เลือก = ทั้งร้าน)</ng-container>
            }
          </legend>
          @if (shop.hasValue()) {
            <app-bundle-products
              [shopId]="shop.value().id"
              [max]="maxProducts()"
              [(picked)]="picked"
            />
          }
        </fieldset>
        <p i18n class="text-xs text-ink-muted">
          ร้านเป็นผู้ออกส่วนลดนี้ ลดจากราคาขายขณะนั้น (รวมราคา Flash Sale) แล้วจึงคิดคูปอง เงื่อนไขแก้ไขไม่ได้หลังสร้าง
          แต่ปิดหรือเปิดได้ตลอด
        </p>
        @if (error()) {
          <p class="text-danger" role="alert">{{ error() }}</p>
        }
        <app-shop-button i18n type="submit" [disabled]="busy()">สร้างโปรโมชัน</app-shop-button>
      </form>

      @if (bundles.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(bundles.error()) }}</p>
      } @else if (bundles.hasValue()) {
        <ul class="space-y-3">
          @for (row of bundles.value(); track row.bundle.id) {
            <li
              class="panel flex flex-wrap items-center justify-between gap-3 text-sm"
              data-testid="managed-bundle"
            >
              <div>
                <p class="font-bold">{{ row.bundle.name }}</p>
                <p>
                  {{ describe(row.bundle) }} ·
                  @if (row.bundle.productIds.length > 0) {
                    <ng-container i18n>สินค้า {{ row.bundle.productIds.length }} อย่าง</ng-container>
                  } @else {
                    <ng-container i18n>ทั้งร้าน</ng-container>
                  }
                </p>
                <p class="text-xs text-ink-muted">
                  <ng-container i18n
                    >ใช้ใน {{ row.orders }} คำสั่งซื้อ · ลดไปแล้ว {{ price(row.discount) }} · หมดอายุ
                    {{ date(row.bundle.expiresAt) }}</ng-container
                  >
                  @if (row.bundle.startsAt; as starts) {
                    · <ng-container i18n>เริ่มใช้ {{ date(starts) }}</ng-container>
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
            <li i18n class="panel text-center text-sm text-ink-muted">ยังไม่มีโปรโมชัน</li>
          }
        </ul>
      } @else {
        <app-skeleton shape="orders" [count]="2" />
      }
    </section>
  `,
})
export class BundlesPageComponent {
  private readonly api = inject(SellerApi);

  readonly shop = httpResource<Shop>(() => '/api/v1/seller/shop');
  readonly bundles = httpResource<ManagedBundle[]>(() => '/api/v1/seller/bundles');
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly describe = describeBundle;
  readonly date = formatDateTime;
  readonly price = formatPrice;

  readonly picked = signal<readonly Pick<ProductCard, 'id' | 'name' | 'imageUrl'>[]>([]);
  readonly form = new FormGroup(
    {
      name: new FormControl('', {
        nonNullable: true,
        validators: [Validators.required, Validators.pattern(/\S/)],
      }),
      kind: new FormControl<BundleKind>('QUANTITY', { nonNullable: true }),
      minQuantity: new FormControl<number | null>(INITIAL.minQuantity, [
        Validators.required,
        Validators.min(2),
        Validators.max(99),
        Validators.pattern(/^\d+$/),
      ]),
      percent: new FormControl<number | null>(INITIAL.percent, [
        Validators.required,
        Validators.min(1),
        Validators.max(90),
        Validators.pattern(/^\d+$/),
      ]),
      startsAt: new FormControl('', { nonNullable: true }),
      expiresAt: new FormControl('', { nonNullable: true, validators: inFuture }),
    },
    { validators: startsBeforeItExpires },
  );
  readonly kind = toSignal(this.form.controls.kind.valueChanges, { initialValue: 'QUANTITY' });
  readonly maxProducts = computed(() => MAX_PRODUCTS[this.kind()]);

  invalid(name: keyof typeof this.form.controls): boolean {
    const control = this.form.controls[name];
    return control.touched && control.invalid;
  }

  async create(): Promise<void> {
    this.form.markAllAsTouched();
    const { name, kind, minQuantity, percent, startsAt, expiresAt } = this.form.getRawValue();
    const productIds = this.picked().map(({ id }) => id);
    const isSet = kind === 'SET';
    if (productIds.length > MAX_PRODUCTS[kind] || (isSet && productIds.length < MIN_SET)) {
      this.error.set(isSet ? $localize`เลือกสินค้าในชุด 2–5 อย่าง` : $localize`เลือกสินค้าได้ไม่เกิน 50 อย่าง`);
      return;
    }
    const { minQuantity: units, ...others } = this.form.controls;
    const complete = Object.values(others).every((control) => control.valid);
    if (!complete || this.form.hasError('period') || (!isSet && units.invalid)) {
      this.error.set($localize`กรุณากรอกข้อมูลโปรโมชันให้ครบและถูกต้อง`);
      return;
    }
    await this.run(async () => {
      await this.api.createBundle({
        name: name.trim(),
        kind,
        productIds,
        minQuantity: isSet ? null : minQuantity,
        percent: percent!,
        startsAt: startsAt ? new Date(startsAt).toISOString() : null,
        expiresAt: new Date(expiresAt).toISOString(),
      });
      this.form.reset(INITIAL);
      this.picked.set([]);
    });
  }

  async toggle(row: ManagedBundle): Promise<void> {
    await this.run(() => this.api.setBundleActive(row.bundle.id, !row.active));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
      this.bundles.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
