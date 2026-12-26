import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ProductPage } from '../../core/api/api.models';
import { CountdownComponent } from '../../shared/ui/countdown.component';
import { ProductStripComponent } from './product-strip.component';

const SHOWN = 10;

/** What is on a limited sale now, the one that ends first at the front. Nothing without one. */
@Component({
  selector: 'app-flash-sale',
  imports: [CountdownComponent, ProductStripComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block empty:hidden' },
  template: `
    @if (items().length > 0) {
      <section class="panel" aria-labelledby="flash-sale" data-testid="flash-sale">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h2 id="flash-sale" class="text-lg font-bold text-brand-primary">
            Flash Sale
            <span class="ml-2 text-sm font-medium text-ink-muted">
              <ng-container i18n>จบใน </ng-container>
              <app-countdown
                class="font-semibold text-brand-primary"
                [until]="items()[0].sale!.endsAt"
                (finished)="products.reload()"
              />
            </span>
          </h2>
          @if (products.value()!.totalItems > items().length) {
            <a
              i18n
              routerLink="/"
              [queryParams]="{ flash: 'true' }"
              class="text-sm font-semibold text-brand-primary hover:underline"
              >ดูทั้งหมด →</a
            >
          }
        </div>
        <app-product-strip class="mt-3" [products]="items()" />
      </section>
    }
  `,
})
export class FlashSaleComponent {
  readonly products = httpResource<ProductPage>(() => ({
    url: '/api/v1/products',
    params: { flash: 'true', size: SHOWN },
  }));
  /** An error hides it: the rest of the page is worth more than a message about this part. */
  readonly items = computed(() => (this.products.hasValue() ? this.products.value().items : []));
}
