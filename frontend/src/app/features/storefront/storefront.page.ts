import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

interface PreviewProduct {
  readonly slug: string;
  readonly name: string;
  readonly shopName: string;
  readonly priceDisplay: string;
  readonly variantHint: string;
}

@Component({
  selector: 'app-storefront-page',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-6">
      <!-- Permitted gradient element #2: Promotional Hero Banner -->
      <div
        class="rounded-2xl bg-linear-to-r from-brand-violet to-brand-pink p-6 text-white shadow-sm md:p-8"
      >
        <div class="max-w-2xl space-y-3">
          <span
            class="inline-block rounded-full bg-white/20 px-3 py-1 text-xs font-semibold tracking-wide uppercase"
          >
            Multi-Vendor Marketplace
          </span>
          <h1 class="text-2xl font-bold tracking-tight md:text-3xl">
            Apirat Shop — ช้อปหลายร้านในตะกร้าเดียว จ่ายครั้งเดียวด้วยระบบจำลอง
          </h1>
          <p class="text-sm text-white/90 md:text-base">
            Phase 1 SSR Storefront Shell พร้อมเชื่อมต่อ Catalog, Multi-shop Cart และ Checkout Saga ในเฟสถัดไป
          </p>
        </div>
      </div>

      <div class="flex items-center justify-between">
        <div>
          <h2 class="text-lg font-bold text-ink-primary">สินค้าแนะนำ (SSR Public Grid)</h2>
          <p class="text-xs text-ink-muted">Responsive 2 / 3 / 5 columns ตามสเปก Mobile-first</p>
        </div>
      </div>

      <!-- Mobile-first product grid: 2 cols mobile, 3 cols tablet, 5 cols desktop -->
      <div
        data-testid="product-grid"
        class="grid grid-cols-2 gap-3 md:grid-cols-3 md:gap-4 xl:grid-cols-5"
      >
        @for (item of previewProducts(); track item.slug) {
          <article
            class="flex flex-col justify-between rounded-2xl border border-border-subtle bg-surface-card p-3.5 shadow-2xs transition-shadow hover:shadow-sm"
          >
            <div class="space-y-2.5">
              <div
                class="flex aspect-square items-center justify-center rounded-xl bg-surface-canvas text-xs font-medium text-ink-muted"
              >
                {{ item.shopName }}
              </div>
              <div class="space-y-1">
                <a
                  [routerLink]="['/products', item.slug]"
                  class="line-clamp-2 text-sm font-semibold text-ink-primary hover:underline"
                >
                  {{ item.name }}
                </a>
                <p class="text-xs text-ink-muted">{{ item.variantHint }}</p>
              </div>
            </div>

            <div class="mt-3 flex items-center justify-between gap-2 pt-2">
              <span class="text-sm font-bold text-brand-violet">฿{{ item.priceDisplay }}</span>
              <!-- Permitted gradient element #3: Primary Button -->
              <app-shop-button variant="primary">ดูสินค้า</app-shop-button>
            </div>
          </article>
        }
      </div>
    </section>
  `,
})
export class StorefrontPageComponent {
  readonly previewProducts = signal<readonly PreviewProduct[]>([
    {
      slug: 'wireless-mechanical-keyboard',
      name: 'Wireless Mechanical Keyboard 75%',
      shopName: 'Nicha Tech Gear',
      priceDisplay: '2,490.00',
      variantHint: '3 switches • 2 colors',
    },
    {
      slug: 'specialty-drip-coffee-set',
      name: 'Chiang Mai Single Origin Drip Set',
      shopName: 'Doi Brew Roastery',
      priceDisplay: '390.00',
      variantHint: 'Light / Medium roast',
    },
    {
      slug: 'ergonomic-desk-mat-xl',
      name: 'Minimalist Felt & Leather Desk Mat',
      shopName: 'Workspace Studio',
      priceDisplay: '650.00',
      variantHint: '2 sizes • 4 colors',
    },
    {
      slug: 'usb-c-gan-charger-100w',
      name: '100W GaN Fast Charger 4-Port',
      shopName: 'Nicha Tech Gear',
      priceDisplay: '1,290.00',
      variantHint: 'Default variant',
    },
    {
      slug: 'linen-oversized-shirt',
      name: 'Breathable Linen Oversized Shirt',
      shopName: 'Bangkok Loom',
      priceDisplay: '790.00',
      variantHint: 'S / M / L / XL',
    },
  ]);
}
