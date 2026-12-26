import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RunningSale } from '../../core/api/api.models';

/** How much of a limited sale is still there. Shows nothing for a sale without a limit. */
@Component({
  selector: 'app-sale-left',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block text-xs' },
  template: `
    @if (sale().quantity !== null) {
      <!-- An inline style would not be allowed in a page from the server -->
      <svg
        class="block h-1.5 w-full rounded-full bg-brand-accent"
        viewBox="0 0 100 1"
        preserveAspectRatio="none"
        aria-hidden="true"
      >
        <rect class="fill-brand-primary" height="1" [attr.width]="taken()" />
      </svg>
      <span i18n class="mt-1 block text-ink-muted" data-testid="sale-left">
        เหลือ {{ sale().left }} จาก {{ sale().quantity }} ชิ้น
      </span>
    }
  `,
})
export class SaleLeftComponent {
  readonly sale = input.required<RunningSale>();
  protected readonly taken = computed(() => {
    const { quantity, left } = this.sale();
    return quantity ? 100 - ((left ?? 0) / quantity) * 100 : 0;
  });
}
