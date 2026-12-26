import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ProductCard } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { RegularPriceComponent } from '../../shared/ui/regular-price.component';
import { SaleLeftComponent } from '../../shared/ui/sale-left.component';

/** A few products in one row that scrolls sideways. */
@Component({
  selector: 'app-product-strip',
  imports: [ProductImageComponent, RegularPriceComponent, RouterLink, SaleLeftComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <!-- "relative" keeps hidden texts of products further right inside the row -->
    <ul class="relative -mx-1 flex gap-3 scroll-row px-1">
      @for (item of products(); track item.id) {
        <li class="w-36 shrink-0">
          <a [routerLink]="['/products', item.slug]" class="block hover:underline">
            <app-product-image
              class="text-3xl"
              [name]="item.name"
              [url]="item.imageUrl"
              [lazy]="true"
            />
            <span class="mt-2 line-clamp-1 text-sm font-semibold">{{ item.name }}</span>
          </a>
          <p class="text-sm font-bold text-brand-primary">
            {{ price(item.minPrice) }}
            @if (item.regularMinPrice > item.minPrice) {
              <app-regular-price class="text-xs" [amount]="item.regularMinPrice" />
            }
          </p>
          @if (item.sale; as sale) {
            <app-sale-left class="mt-1" [sale]="sale" />
          }
        </li>
      }
    </ul>
  `,
})
export class ProductStripComponent {
  readonly products = input.required<readonly ProductCard[]>();
  readonly price = formatPrice;
}
