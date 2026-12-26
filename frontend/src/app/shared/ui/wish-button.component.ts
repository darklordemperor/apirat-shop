import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { WishlistStore } from '../../core/wishlist.store';

@Component({
  selector: 'app-wish-button',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button
      type="button"
      class="grid size-9 place-items-center rounded-full border border-border-subtle bg-surface-card text-brand-primary shadow-xs hover:border-brand-primary"
      ariaLabel="รายการโปรด: {{ name() }}"
      i18n-ariaLabel
      [attr.aria-pressed]="wished()"
      [title]="title()"
      (click)="wishlist.toggle(productId())"
    >
      <svg
        aria-hidden="true"
        viewBox="0 0 24 24"
        class="size-5 stroke-current stroke-[1.75] [stroke-linejoin:round]"
        [class]="wished() ? 'fill-current' : 'fill-none'"
      >
        <path
          d="M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20z"
        />
      </svg>
    </button>
  `,
})
export class WishButtonComponent {
  readonly productId = input.required<string>();
  readonly name = input.required<string>();
  protected readonly wishlist = inject(WishlistStore);
  readonly wished = computed(() => this.wishlist.has(this.productId()));
  readonly title = computed(() =>
    this.wished() ? $localize`นำออกจากรายการโปรด` : $localize`เพิ่มในรายการโปรด`,
  );
}
