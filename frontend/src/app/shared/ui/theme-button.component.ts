import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ThemeSwitch } from '../../core/theme';

/** Shows what it changes to: the moon while it is light. The style decides, because the server does not know. */
@Component({
  selector: 'app-theme-button',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'inline-flex' },
  template: `
    <button
      type="button"
      class="hover:opacity-80"
      aria-label="สลับโหมดสว่าง/มืด"
      i18n-aria-label
      (click)="theme.toggle()"
    >
      <svg
        aria-hidden="true"
        class="size-5"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        stroke-width="1.8"
        stroke-linecap="round"
        stroke-linejoin="round"
      >
        <path class="dark:hidden" d="M20 14.5A8.5 8.5 0 0 1 9.5 4 8.5 8.5 0 1 0 20 14.5z" />
        <path
          class="hidden dark:block"
          d="M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"
        />
      </svg>
    </button>
  `,
})
export class ThemeButtonComponent {
  protected readonly theme = inject(ThemeSwitch);
}
