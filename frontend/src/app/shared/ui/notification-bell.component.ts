import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { NotificationStore } from '../../core/notification.store';

@Component({
  selector: 'app-notification-bell',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/notifications" class="relative block p-1" [attr.aria-label]="label()">
      <svg
        aria-hidden="true"
        viewBox="0 0 24 24"
        class="size-6 fill-none stroke-current stroke-[1.75] [stroke-linecap:round] [stroke-linejoin:round]"
      >
        <path
          d="M12 3.5a5.5 5.5 0 0 0-5.5 5.5v4L4.5 16.5h15L17.5 13V9A5.5 5.5 0 0 0 12 3.5zM10 19.5a2 2 0 0 0 4 0"
        />
      </svg>
      @if (store.unread() > 0) {
        <span
          aria-hidden="true"
          data-testid="unread-badge"
          class="absolute -top-0.5 -right-1 min-w-4 rounded-full bg-brand-accent px-1 text-center text-[0.65rem] leading-4 font-bold text-brand-primary"
          >{{ unread() }}</span
        >
      }
    </a>
  `,
})
export class NotificationBellComponent {
  protected readonly store = inject(NotificationStore);
  /** Also in the label: people who speak to their computer say what they see. */
  readonly unread = computed(() => (this.store.unread() > 99 ? '99+' : `${this.store.unread()}`));
  readonly label = computed(() =>
    this.store.unread() > 0
      ? $localize`การแจ้งเตือน ยังไม่อ่าน ${this.unread()}`
      : $localize`การแจ้งเตือน`,
  );
}
