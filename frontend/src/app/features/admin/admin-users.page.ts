import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Page, UserProfile } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { ReasonFormComponent } from './reason-form.component';
import { LOCALE } from '../../core/language';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-admin-users-page',
  imports: [ReasonFormComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form class="mb-3 flex flex-wrap gap-2" (submit)="$event.preventDefault(); search(text.value)">
      <input
        #text
        type="search"
        class="field-input min-w-0 flex-1"
        maxlength="100"
        aria-label="ค้นหาชื่อหรืออีเมล"
        i18n-aria-label
        placeholder="ค้นหาชื่อหรืออีเมล"
        i18n-placeholder
      />
      <app-shop-button i18n type="submit" variant="secondary">ค้นหา</app-shop-button>
      <select
        aria-label="สถานะผู้ใช้"
        i18n-aria-label
        class="field-select sm:w-44"
        (change)="filter($any($event.target).value)"
      >
        <option i18n value="">ทุกสถานะ</option>
        <option i18n value="false">ใช้งานได้</option>
        <option i18n value="true">ถูกระงับ</option>
      </select>
    </form>
    @if (notice()) {
      <p class="mb-3 text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
    }
    @if (error()) {
      <p class="mb-3 text-sm text-danger" role="alert">{{ error() }}</p>
    }
    @if (users.error()) {
      <p class="panel text-sm text-danger" role="alert">{{ message(users.error()) }}</p>
    } @else if (users.hasValue()) {
      <p i18n class="mb-2 text-xs text-ink-muted" role="status">
        พบ {{ users.value().totalItems.toLocaleString(locale) }} บัญชี
      </p>
      <ul class="space-y-2">
        @for (user of users.value().items; track user.id) {
          <li class="panel flex flex-wrap items-center justify-between gap-3 text-sm">
            <div class="min-w-0">
              <p class="truncate font-semibold">{{ user.displayName }}</p>
              <p class="truncate text-xs text-ink-muted">{{ user.username }} · {{ user.email }}</p>
              @if (user.blocked) {
                <p i18n class="text-xs font-semibold text-danger">ถูกระงับ</p>
              }
            </div>
            <div class="flex flex-wrap gap-2">
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="busyId() !== ''"
                (pressed)="removeAuthenticators(user)"
              >
                ปิดการยืนยันสองขั้น
              </app-shop-button>
              <app-shop-button
                variant="secondary"
                [disabled]="busyId() !== ''"
                (pressed)="user.blocked ? setBlocked(user, false) : blockingId.set(user.id)"
              >
                @if (user.blocked) {
                  <ng-container i18n>ยกเลิกระงับ</ng-container>
                } @else {
                  <ng-container i18n>ระงับผู้ใช้</ng-container>
                }
              </app-shop-button>
            </div>
            @if (blockingId() === user.id) {
              <app-reason-form
                warning="ผู้ใช้จะเข้าสู่ระบบไม่ได้ ถ้าเป็นผู้ขาย สินค้าจะถูกซ่อน และคำสั่งซื้อที่ยังไม่จัดส่งจะถูกยกเลิกพร้อมคืนเงิน"
                i18n-warning
                confirmLabel="ยืนยันระงับ"
                i18n-confirmLabel
                [busy]="busyId() !== ''"
                (confirmed)="setBlocked(user, true, $event)"
                (cancelled)="blockingId.set('')"
              />
            }
          </li>
        } @empty {
          <li i18n class="panel text-center text-sm text-ink-muted">ไม่พบผู้ใช้</li>
        }
      </ul>
      <!-- Unblocking the last user of a page can leave this page empty -->
      @if (users.value().totalPages > 1 || page() > 0) {
        <div class="mt-3 flex items-center justify-center gap-3 text-sm">
          <app-shop-button
            i18n
            variant="secondary"
            [disabled]="page() === 0"
            (pressed)="page.set(page() - 1)"
          >
            ก่อนหน้า
          </app-shop-button>
          <span>{{ page() + 1 }} / {{ users.value().totalPages }}</span>
          <app-shop-button
            i18n
            variant="secondary"
            [disabled]="page() + 1 >= users.value().totalPages"
            (pressed)="page.set(page() + 1)"
          >
            ถัดไป
          </app-shop-button>
        </div>
      }
    } @else {
      <app-skeleton class="pt-6" shape="rows" [count]="6" />
    }
  `,
})
export class AdminUsersPageComponent {
  readonly locale = LOCALE;
  private readonly api = inject(AdminApi);

  readonly page = signal(0);
  readonly query = signal('');
  readonly blocked = signal<'' | 'true' | 'false'>('');
  readonly users = httpResource<Page<UserProfile>>(() => {
    const blocked = this.blocked();
    return {
      url: '/api/v1/admin/users',
      params: { q: this.query(), page: this.page(), ...(blocked && { blocked }) },
    };
  });
  /** The user whose block waits for a reason. */
  readonly blockingId = signal('');
  readonly busyId = signal('');
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;

  search(text: string): void {
    this.query.set(text.trim());
    this.page.set(0);
  }

  filter(blocked: '' | 'true' | 'false'): void {
    this.blocked.set(blocked);
    this.page.set(0);
  }

  async setBlocked(user: UserProfile, blocked: boolean, reason?: string): Promise<void> {
    await this.run(user, async () => {
      await this.api.setUserBlocked(user.id, blocked, reason);
      this.blockingId.set('');
      this.users.reload();
    });
  }

  /** Only after the admin made sure that it is the user who asks: the password alone is enough afterwards. */
  async removeAuthenticators(user: UserProfile): Promise<void> {
    const question = $localize`ปิดการยืนยันสองขั้นและลบพาสคีย์ของ "${user.displayName}" ใช่หรือไม่? ทำเมื่อเจ้าของบัญชีทำโทรศัพท์หายและยืนยันตัวตนแล้วเท่านั้น`;
    if (confirm(question)) {
      await this.run(user, async () => {
        await this.api.removeAuthenticators(user.id);
        this.notice.set($localize`${user.displayName} เข้าสู่ระบบด้วยรหัสผ่านอย่างเดียวได้แล้ว`);
      });
    }
  }

  private async run(user: UserProfile, action: () => Promise<void>): Promise<void> {
    this.busyId.set(user.id);
    this.notice.set('');
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busyId.set('');
    }
  }
}
