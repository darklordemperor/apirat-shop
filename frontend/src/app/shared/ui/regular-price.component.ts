import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { formatPrice } from '../format-price';

/** The price before a sale, next to the lower one. */
@Component({
  selector: 'app-regular-price',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <s class="font-normal text-ink-muted"
      ><span i18n class="sr-only">ราคาปกติ </span>{{ price(amount()) }}</s
    >
  `,
})
export class RegularPriceComponent {
  readonly amount = input.required<number>();
  protected readonly price = formatPrice;
}
