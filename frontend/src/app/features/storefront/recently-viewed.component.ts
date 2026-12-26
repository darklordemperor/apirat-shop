import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { ProductCard } from '../../core/api/api.models';
import { RecentlyViewed } from '../../core/recently-viewed';
import { ProductStripComponent } from './product-strip.component';

const SHOWN = 12;

/** What this browser looked at before, without the product of the page. Nothing when there is none. */
@Component({
  selector: 'app-recently-viewed',
  imports: [ProductStripComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block empty:hidden' },
  template: `
    @if (products.hasValue() && products.value().length > 0) {
      <section class="panel" data-testid="recently-viewed">
        <div class="mb-3 flex items-center justify-between gap-2">
          <h2 i18n class="text-lg font-bold">สินค้าที่เพิ่งดู</h2>
          <button
            i18n
            type="button"
            class="text-sm font-medium text-brand-primary hover:underline"
            (click)="viewed.clear()"
          >
            ล้างรายการ
          </button>
        </div>
        <app-product-strip [products]="products.value()" />
      </section>
    }
  `,
})
export class RecentlyViewedComponent {
  /** The product of the page. */
  readonly except = input<string>();
  protected readonly viewed = inject(RecentlyViewed);

  /** As text, so that adding the product of the page does not load the others again. */
  private readonly ids = computed(() =>
    this.viewed
      .items()
      .filter((id) => id !== this.except())
      .slice(0, SHOWN)
      .join(),
  );
  /** Those that are not sold any more are left out. An error hides all. */
  readonly products = httpResource<readonly ProductCard[]>(() =>
    this.ids() ? { url: '/api/v1/products/cards', params: { ids: this.ids() } } : undefined,
  );
}
