import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Banner } from '../../core/api/api.models';

/** Wide pictures side by side. They never move by themselves: people read at different speeds. */
@Component({
  selector: 'app-banners',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <ul
      class="flex snap-x gap-3 scroll-row"
      aria-label="แบนเนอร์"
      i18n-aria-label
      data-testid="banners"
    >
      @for (banner of shown(); track banner.id) {
        <li
          class="shrink-0 snap-start"
          [class]="shown().length > 1 ? 'w-11/12 md:w-1/2' : 'w-full'"
        >
          <a class="block rounded-2xl" [routerLink]="banner.address">
            <img
              class="aspect-3/1 w-full rounded-2xl bg-surface-canvas object-cover"
              width="1500"
              height="500"
              [alt]="banner.title"
              [attr.fetchpriority]="$first ? 'high' : null"
              [src]="banner.imageUrl"
            />
          </a>
        </li>
      }
    </ul>
  `,
})
export class BannersComponent {
  private readonly router = inject(Router);
  readonly banners = input.required<readonly Banner[]>();
  protected readonly shown = computed(() =>
    // As a text, the part after "?" would become a part of the path
    this.banners().map((banner) => ({ ...banner, address: this.router.parseUrl(banner.link) })),
  );
}
