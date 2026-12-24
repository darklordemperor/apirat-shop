import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { AppNotification, Page } from '../../core/api/api.models';
import { MessageSettingsComponent } from './message-settings.component';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { NotificationStore } from '../../core/notification.store';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { notificationText } from './notification-text';

@Component({
  selector: 'app-notifications-page',
  imports: [MessageSettingsComponent, RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">การแจ้งเตือน</h1>
      <app-message-settings />
      @if (notifications.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(notifications.error()) }}</p>
      } @else if (notifications.hasValue()) {
        <ul class="space-y-2">
          @for (item of items(); track item.id) {
            <li>
              <a
                [routerLink]="item.link"
                class="panel block hover:border-brand-primary"
                [class.border-l-4]="!item.read"
                [class.border-l-brand-primary]="!item.read"
              >
                <span class="flex flex-wrap items-baseline justify-between gap-x-3">
                  <span class="font-semibold">
                    {{ item.title }}
                    @if (!item.read) {
                      <span i18n class="discount ml-1 text-xs">ใหม่</span>
                    }
                  </span>
                  <span class="text-xs text-ink-muted">{{ item.time }}</span>
                </span>
                <span class="mt-1 block text-sm text-ink-muted">{{ item.body }}</span>
              </a>
            </li>
          } @empty {
            <li i18n class="panel text-center text-sm text-ink-muted">ยังไม่มีการแจ้งเตือน</li>
          }
        </ul>
        @if (notifications.value().totalPages > 1) {
          <div class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ notifications.value().totalPages }}</span>
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() + 1 >= notifications.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
        <p i18n class="text-xs text-ink-muted">เก็บไว้ 90 วัน</p>
      } @else {
        <app-skeleton shape="rows" [count]="6" />
      }
    </section>
  `,
})
export class NotificationsPageComponent {
  private readonly api = inject(ShopApi);
  private readonly store = inject(NotificationStore);

  readonly page = signal(0);
  readonly notifications = httpResource<Page<AppNotification>>(() => ({
    url: '/api/v1/notifications',
    params: { page: this.page() },
  }));
  readonly items = computed(() =>
    this.notifications.hasValue()
      ? this.notifications.value().items.map((item) => ({
          ...item,
          ...notificationText(item),
          time: formatDateTime(item.createdAt),
        }))
      : [],
  );
  readonly message = problemMessage;

  constructor() {
    // What is on the screen counts as read; the marks stay until the page is opened again
    effect(() => {
      const newest = this.items().find((item) => !item.read);
      if (newest) {
        untracked(() => void this.markRead(newest.createdAt));
      }
    });
  }

  private async markRead(until: string): Promise<void> {
    try {
      await this.api.markNotificationsRead(until);
      this.store.refresh();
    } catch {
      // They stay unread, and the next visit tries again
    }
  }
}
