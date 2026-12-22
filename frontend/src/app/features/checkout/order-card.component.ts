import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Order } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';
import { ORDER_STATUS_LABELS } from './order-status';

@Component({
  selector: 'app-order-card',
  host: { class: 'block' },
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <article class="panel text-sm" data-testid="order">
      <div class="flex items-center justify-between gap-3">
        <h2 class="font-bold">{{ order().shopName }}</h2>
        <span class="text-xs font-semibold text-brand-violet">{{ labels[order().status] }}</span>
      </div>
      <ul class="mt-2 divide-y divide-border-subtle">
        @for (item of order().items; track item.variantId) {
          <li class="flex justify-between gap-3 py-2">
            <div class="min-w-0">
              <a [routerLink]="['/products', item.productSlug]" class="font-medium hover:underline">
                {{ item.productName }}
              </a>
              <p class="text-xs text-ink-muted">
                {{ item.optionLabel }} {{ price(item.unitPrice) }} × {{ item.quantity }}
              </p>
            </div>
          </li>
        }
      </ul>
      <p class="border-t border-border-subtle pt-2 text-right">
        <span class="text-xs text-ink-muted">รวมค่าจัดส่ง {{ price(order().shippingFee) }}</span>
        <span class="ml-2 font-bold text-brand-violet">{{ price(order().total) }}</span>
      </p>
    </article>
  `,
})
export class OrderCardComponent {
  readonly order = input.required<Order>();
  readonly labels = ORDER_STATUS_LABELS;
  readonly price = formatPrice;
}
