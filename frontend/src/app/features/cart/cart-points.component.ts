import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { RouterLink } from '@angular/router';
import { CheckoutPreview } from '../../core/api/api.models';
import { formatPrice } from '../../shared/format-price';

/** The points of the customer: how many can be used here, and how many come with this order. */
@Component({
  selector: 'app-cart-points',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-1', 'data-testid': 'cart-points' },
  template: `
    @if (points().usable > 0) {
      <label class="flex items-start gap-2 font-medium">
        <input
          type="checkbox"
          class="mt-0.5 size-4 shrink-0 accent-brand-primary"
          [checked]="use()"
          (change)="use.set($any($event.target).checked)"
        />
        <span i18n>ใช้ {{ number(points().usable) }} แต้ม ลด {{ price(points().usable) }}</span>
      </label>
    }
    @if (points().balance > 0 || points().earned > 0) {
      <p class="text-xs text-ink-muted">
        @if (points().balance > 0) {
          <a i18n routerLink="/points" class="font-medium text-brand-primary hover:underline"
            >มี {{ number(points().balance) }} แต้ม</a
          >
        }
        @if (points().balance > 0 && points().earned > 0) {
          ·
        }
        @if (points().earned > 0) {
          <span i18n>รับอีก {{ number(points().earned) }} แต้มเมื่อได้รับสินค้า</span>
        }
      </p>
    }
  `,
})
export class CartPointsComponent {
  readonly points = input.required<CheckoutPreview['points']>();
  readonly use = model.required<boolean>();

  readonly price = formatPrice;

  number(points: number): string {
    return points.toLocaleString('en-US');
  }
}
