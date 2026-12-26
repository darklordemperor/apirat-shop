import { ChangeDetectionStrategy, Component, input, linkedSignal } from '@angular/core';
import { productInitial } from '../product-initial';

const UPLOADED = '/api/v1/products/pictures/';

/** Square product picture, or the first letter of the name when there is none or it cannot be loaded. */
@Component({
  selector: 'app-product-image',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    @if (shown(); as src) {
      <img
        class="aspect-square w-full rounded-xl bg-surface-canvas object-cover"
        width="800"
        height="800"
        [alt]="name()"
        [attr.loading]="lazy() ? 'lazy' : null"
        [src]="src"
        (error)="shown.set(null)"
      />
    } @else {
      <div
        aria-hidden="true"
        class="flex aspect-square items-center justify-center rounded-xl bg-surface-canvas font-bold text-brand-primary/40"
      >
        {{ initial(name()) }}
      </div>
    }
  `,
})
export class ProductImageComponent {
  readonly name = input.required<string>();
  readonly url = input.required<string | null>();
  /** For lists: load the small copy, and only when it comes near the screen. */
  readonly lazy = input(false);
  /** Orders can point to a picture that no longer exists. */
  protected readonly shown = linkedSignal(() => {
    const url = this.url();
    return this.lazy() && url?.startsWith(UPLOADED) ? `${url}?size=small` : url;
  });
  readonly initial = productInitial;
}
