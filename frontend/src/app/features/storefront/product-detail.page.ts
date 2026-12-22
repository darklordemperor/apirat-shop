import { HttpErrorResponse, httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  linkedSignal,
  RESPONSE_INIT,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Title } from '@angular/platform-browser';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { ProductDetail } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { productInitial } from '../../shared/product-initial';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

@Component({
  selector: 'app-product-detail-page',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/" class="text-sm font-medium text-brand-violet hover:underline">
      ← กลับหน้าร้าน
    </a>

    @if (product.hasValue()) {
      @let item = product.value();
      <article class="panel mt-3 grid gap-6 md:grid-cols-2">
        <div
          aria-hidden="true"
          class="flex aspect-square items-center justify-center rounded-xl bg-surface-canvas text-7xl font-bold text-brand-violet/40"
        >
          {{ initial(item.name) }}
        </div>

        <div class="space-y-5">
          <div>
            <p class="text-xs font-medium text-ink-muted">{{ item.category.name }}</p>
            <h1 class="mt-1 text-xl font-bold text-ink-primary">{{ item.name }}</h1>
            <p data-testid="product-price" class="mt-2 text-2xl font-bold text-brand-violet">
              {{ selectedVariant() ? price(selectedVariant()!.price) : 'ไม่มีตัวเลือกนี้' }}
            </p>
          </div>

          @for (group of item.optionGroups; track group.name; let groupIndex = $index) {
            <fieldset>
              <legend class="text-sm font-semibold text-ink-primary">{{ group.name }}</legend>
              <div class="mt-2 flex flex-wrap gap-2">
                @for (value of group.values; track value) {
                  <button
                    type="button"
                    [attr.aria-pressed]="selection()[groupIndex] === value"
                    [class]="optionClass(groupIndex, value)"
                    (click)="select(groupIndex, value)"
                  >
                    {{ value }}
                  </button>
                }
              </div>
            </fieldset>
          }

          <div class="text-sm text-ink-muted">
            <p>
              ขายโดย <span class="font-semibold text-ink-primary">{{ item.shop.name }}</span>
            </p>
            <p>ค่าจัดส่งต่อร้าน {{ price(item.shop.shippingFee) }}</p>
            @if (selectedVariant(); as variant) {
              <p>SKU: {{ variant.sku }}</p>
            }
          </div>

          <app-shop-button [disabled]="true">เพิ่มลงตะกร้า (เร็ว ๆ นี้)</app-shop-button>
        </div>

        <div class="md:col-span-2">
          <h2 class="font-bold text-ink-primary">รายละเอียดสินค้า</h2>
          <p class="mt-2 text-sm whitespace-pre-line text-ink-muted">{{ item.description }}</p>
        </div>
      </article>
    } @else if (product.error()) {
      <div class="panel mt-3 text-center" role="alert">
        @if (notFound()) {
          <h1 class="text-lg font-bold text-ink-primary">ไม่พบสินค้านี้</h1>
          <p class="mt-1 text-sm text-ink-muted">สินค้าอาจถูกลบหรือปิดการขายแล้ว</p>
        } @else {
          <p class="text-sm text-ink-muted">โหลดสินค้าไม่สำเร็จ</p>
          <div class="mt-3">
            <app-shop-button variant="secondary" (pressed)="product.reload()">
              ลองใหม่
            </app-shop-button>
          </div>
        }
      </div>
    } @else {
      <p class="mt-6 text-center text-sm text-ink-muted" role="status">กำลังโหลดสินค้า…</p>
    }
  `,
})
export class ProductDetailPageComponent {
  private readonly route = inject(ActivatedRoute);
  private readonly slug = toSignal(
    this.route.paramMap.pipe(map((params) => params.get('slug') ?? '')),
    { initialValue: this.route.snapshot.paramMap.get('slug') ?? '' },
  );

  readonly product = httpResource<ProductDetail>(
    () => `/api/v1/products/${encodeURIComponent(this.slug())}`,
  );
  readonly notFound = computed(() => {
    const error = this.product.error();
    return error instanceof HttpErrorResponse && error.status === 404;
  });

  /** Starts on the first variant and resets when another product loads. */
  readonly selection = linkedSignal<readonly string[]>(() =>
    this.product.hasValue() ? (this.product.value().variants[0]?.optionValues ?? []) : [],
  );
  readonly selectedVariant = computed(() => this.findVariant(this.selection()));

  readonly price = formatPrice;
  readonly initial = productInitial;

  constructor() {
    const title = inject(Title);
    const responseInit = inject(RESPONSE_INIT, { optional: true });
    effect(() => {
      if (this.product.hasValue()) {
        title.setTitle(`${this.product.value().name} — Apirat Shop`);
      } else if (this.product.error() && responseInit) {
        // Tell crawlers the truth instead of a 200 page that says "not found"
        responseInit.status = this.notFound() ? 404 : 503;
      }
    });
  }

  select(groupIndex: number, value: string): void {
    this.selection.update((current) => replaceAt(current, groupIndex, value));
  }

  optionClass(groupIndex: number, value: string): string {
    const base = 'rounded-xl border px-3 py-1.5 text-sm ';
    if (this.selection()[groupIndex] === value) {
      return base + 'border-brand-violet font-semibold text-brand-violet';
    }
    return this.findVariant(replaceAt(this.selection(), groupIndex, value))
      ? base + 'border-border-subtle text-ink-primary hover:border-brand-violet'
      : base + 'border-dashed border-border-subtle text-ink-muted line-through';
  }

  private findVariant(optionValues: readonly string[]) {
    if (!this.product.hasValue()) {
      return undefined;
    }
    return this.product
      .value()
      .variants.find((variant) => variant.optionValues.every((v, i) => v === optionValues[i]));
  }
}

function replaceAt(values: readonly string[], index: number, value: string): readonly string[] {
  return values.map((current, i) => (i === index ? value : current));
}
