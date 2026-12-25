import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { OrderDetail, TaxInvoice } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatDate, inThailand } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { isTaxId } from '../../shared/tax-id';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { returnedQuantity } from './order-status';

/** Asks for the tax invoice of an order once, and prints it. */
@Component({
  selector: 'app-tax-invoice-page',
  imports: [
    OnlyCharactersDirective,
    ReactiveFormsModule,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'mx-auto block max-w-2xl' },
  template: `
    <div class="mb-3 flex items-center justify-between gap-3 print:hidden">
      <a i18n routerLink="/orders" class="text-sm font-medium text-brand-primary hover:underline">
        ← คำสั่งซื้อของฉัน
      </a>
      @if (invoice.hasValue() && invoice.value()) {
        <app-shop-button i18n (pressed)="print()">พิมพ์หรือบันทึก PDF</app-shop-button>
      }
    </div>

    @if (detail.error() ?? invoice.error(); as problem) {
      <p class="panel text-sm text-danger" role="alert">{{ message(problem) }}</p>
    } @else if (!detail.hasValue() || invoice.isLoading()) {
      <app-skeleton class="panel" shape="lines" [count]="12" />
    } @else {
      @let order = detail.value().order;
      @if (invoice.value(); as paper) {
        <article
          class="panel space-y-5 text-sm print:border-0 print:p-0"
          aria-labelledby="invoice-heading"
        >
          <header class="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h1 i18n id="invoice-heading" class="text-xl font-bold">ใบกำกับภาษี (จำลอง)</h1>
              <p class="text-ink-muted">Apirat Shop</p>
            </div>
            <dl class="grid grid-cols-[auto_auto] gap-x-3">
              <dt i18n class="text-ink-muted">เลขที่</dt>
              <dd class="text-right font-mono" data-testid="invoice-number">{{ paper.number }}</dd>
              <dt i18n class="text-ink-muted">วันที่ออก</dt>
              <dd class="text-right">{{ day(paper.issuedAt) }}</dd>
              <dt i18n class="text-ink-muted">คำสั่งซื้อ</dt>
              <dd class="text-right font-mono">{{ order.id.slice(0, 8).toUpperCase() }}</dd>
            </dl>
          </header>
          <div class="grid gap-4 sm:grid-cols-2 print:grid-cols-2">
            <section>
              <h2 i18n class="font-semibold">ผู้ขาย</h2>
              <p>{{ order.shopName }}</p>
            </section>
            <section>
              <h2 i18n class="font-semibold">ผู้ซื้อ</h2>
              <p class="break-words">{{ paper.name }}</p>
              <p i18n>เลขประจำตัวผู้เสียภาษี {{ paper.taxId }}</p>
              <p class="break-words whitespace-pre-line text-ink-muted">{{ paper.address }}</p>
            </section>
          </div>
          <table class="w-full">
            <thead>
              <tr class="border-b border-border-subtle text-left">
                <th i18n scope="col" class="py-2 font-semibold">รายการ</th>
                <th i18n scope="col" class="py-2 text-right font-semibold">จำนวน</th>
                <th i18n scope="col" class="py-2 pl-3 text-right font-semibold">รวม</th>
              </tr>
            </thead>
            <tbody>
              @for (line of lines(); track line.variantId) {
                <tr class="break-inside-avoid border-b border-border-subtle align-top">
                  <td class="py-2">
                    {{ line.name }}
                    <span class="block text-xs text-ink-muted">{{ line.option }}</span>
                  </td>
                  <td class="py-2 text-right">{{ line.quantity }}</td>
                  <td class="py-2 pl-3 text-right">{{ price(line.amount) }}</td>
                </tr>
              }
            </tbody>
          </table>
          <dl class="ml-auto grid max-w-xs grid-cols-2 gap-1">
            <dt i18n class="text-ink-muted">ค่าจัดส่ง</dt>
            <dd class="text-right">{{ price(order.shippingFee) }}</dd>
            @if (discount() > 0) {
              <dt i18n class="text-ink-muted">ส่วนลด</dt>
              <dd class="text-right">−{{ price(discount()) }}</dd>
            }
            <dt i18n class="text-ink-muted">มูลค่าก่อนภาษี</dt>
            <dd class="text-right">{{ price(paper.net) }}</dd>
            <dt i18n class="text-ink-muted">ภาษีมูลค่าเพิ่ม 7%</dt>
            <dd class="text-right" data-testid="invoice-vat">{{ price(paper.vat) }}</dd>
            <dt i18n class="font-bold">รวมทั้งหมด</dt>
            <dd class="text-right font-bold" data-testid="invoice-total">
              {{ price(paper.total) }}
            </dd>
          </dl>
          <p i18n class="text-xs text-ink-muted">
            เอกสารจากระบบร้านค้าจำลอง ไม่มีการชำระเงินจริง ใช้ยื่นภาษีไม่ได้
          </p>
        </article>
      } @else if (order.status !== 'COMPLETED') {
        <p i18n class="panel text-sm">ขอใบกำกับภาษีได้หลังจากยืนยันรับสินค้าแล้ว</p>
      } @else {
        <form class="panel space-y-3 text-sm" [formGroup]="form" (ngSubmit)="issue()">
          <h1 i18n class="text-xl font-bold">ขอใบกำกับภาษี (จำลอง)</h1>
          <p i18n class="text-ink-muted">
            คำสั่งซื้อละ 1 ใบ ออกแล้วแก้ไขไม่ได้ กรุณาตรวจข้อมูลก่อนส่ง และอย่าใช้เลขของคนอื่น
          </p>
          <label class="block font-medium">
            <ng-container i18n>ชื่อบุคคลหรือบริษัท</ng-container>
            <input
              class="field-input mt-1"
              autocomplete="organization"
              maxlength="200"
              formControlName="name"
            />
            @if (invalid('name')) {
              <span i18n class="field-error">กรอกชื่อ</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>เลขประจำตัวผู้เสียภาษี</ng-container>
            <input
              appOnly="digits"
              class="field-input mt-1"
              inputmode="numeric"
              autocomplete="off"
              maxlength="13"
              formControlName="taxId"
            />
            @if (invalid('taxId')) {
              <span i18n class="field-error">เลข 13 หลักไม่ถูกต้อง กรุณาตรวจอีกครั้ง</span>
            }
          </label>
          <label class="block font-medium">
            <ng-container i18n>ที่อยู่ในใบกำกับภาษี</ng-container>
            <textarea
              class="field-input mt-1"
              rows="3"
              maxlength="500"
              formControlName="address"
            ></textarea>
            @if (invalid('address')) {
              <span i18n class="field-error">กรอกที่อยู่</span>
            }
          </label>
          @if (error()) {
            <p class="text-danger" role="alert">{{ error() }}</p>
          }
          <app-shop-button i18n type="submit" [disabled]="busy()">ออกใบกำกับภาษี</app-shop-button>
        </form>
      }
    }
  `,
})
export class TaxInvoicePageComponent {
  private readonly id = encodeURIComponent(
    inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '',
  );
  private readonly api = inject(ShopApi);

  readonly detail = httpResource<OrderDetail>(() => `/api/v1/orders/${this.id}`);
  /** Null until the customer asked for it. */
  readonly invoice = httpResource<TaxInvoice | null>(() => `/api/v1/orders/${this.id}/tax-invoice`);
  /** What the customer kept: units that went back are not invoiced. */
  readonly lines = computed(() => {
    if (!this.detail.hasValue()) {
      return [];
    }
    const order = this.detail.value().order;
    return order.items
      .map((item) => {
        const quantity = item.quantity - returnedQuantity(order, item);
        const paid = item.unitPrice * item.quantity - item.discount;
        return {
          variantId: item.variantId,
          name: item.productName,
          option: item.optionLabel,
          quantity,
          amount: Math.round((paid * quantity * 100) / item.quantity) / 100,
        };
      })
      .filter((line) => line.quantity > 0);
  });
  /** Everything that made it cheaper than the lines and the delivery. */
  readonly discount = computed(() => {
    const paper = this.invoice.hasValue() ? this.invoice.value() : null;
    if (!paper || !this.detail.hasValue()) {
      return 0;
    }
    const full = this.lines().reduce((sum, line) => sum + line.amount, 0);
    return Math.round((full + this.detail.value().order.shippingFee - paper.total) * 100) / 100;
  });
  readonly form = new FormGroup({
    name: text(Validators.pattern(/\S/)),
    taxId: text((control) => (isTaxId(control.value) ? null : { taxId: true })),
    address: text(Validators.pattern(/\S/)),
  });
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly day = (time: string) => formatDate(inThailand(time).slice(0, 10));
  readonly price = formatPrice;

  constructor() {
    effect(() => {
      if (this.detail.hasValue()) {
        const { recipientName, address } = this.detail.value().shipTo;
        untracked(() => this.form.patchValue({ name: recipientName, address }));
      }
    });
  }

  invalid(name: 'name' | 'taxId' | 'address'): boolean {
    const control = this.form.controls[name];
    return control.touched && control.invalid;
  }

  async issue(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.issueTaxInvoice(this.id, this.form.getRawValue());
      this.invoice.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  print(): void {
    window.print();
  }
}

function text(validator: ValidatorFn): FormControl<string> {
  return new FormControl('', { nonNullable: true, validators: [Validators.required, validator] });
}
