import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { UserProfile } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

const PAGE_SIZE = 20;

@Component({
  selector: 'app-admin-users-page',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error()) {
      <p class="mb-3 text-sm text-brand-pink" role="alert">{{ error() }}</p>
    }
    @if (users.error()) {
      <p class="panel text-sm text-brand-pink" role="alert">{{ message(users.error()) }}</p>
    } @else if (users.hasValue()) {
      <ul class="space-y-2">
        @for (user of users.value(); track user.id) {
          <li class="panel flex flex-wrap items-center justify-between gap-3 text-sm">
            <div class="min-w-0">
              <p class="truncate font-semibold">{{ user.displayName }}</p>
              <p class="truncate text-xs text-ink-muted">{{ user.username }} · {{ user.email }}</p>
              @if (user.blocked) {
                <p class="text-xs font-semibold text-brand-pink">ถูกระงับ</p>
              }
            </div>
            <app-shop-button
              variant="secondary"
              [disabled]="busyId() !== ''"
              (pressed)="toggleBlock(user)"
            >
              {{ user.blocked ? 'ยกเลิกระงับ' : 'ระงับผู้ใช้' }}
            </app-shop-button>
          </li>
        } @empty {
          <li class="panel text-center text-sm text-ink-muted">ไม่มีผู้ใช้</li>
        }
      </ul>
      <div class="mt-3 flex justify-center gap-3">
        @if (offset() > 0) {
          <app-shop-button variant="secondary" (pressed)="offset.set(offset() - pageSize)">
            ก่อนหน้า
          </app-shop-button>
        }
        @if (users.value().length === pageSize) {
          <app-shop-button variant="secondary" (pressed)="offset.set(offset() + pageSize)">
            ถัดไป
          </app-shop-button>
        }
      </div>
    } @else {
      <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
    }
  `,
})
export class AdminUsersPageComponent {
  private readonly api = inject(ShopApi);

  readonly pageSize = PAGE_SIZE;
  readonly offset = signal(0);
  readonly users = httpResource<readonly UserProfile[]>(() => ({
    url: '/api/v1/admin/users',
    params: { limit: PAGE_SIZE, offset: this.offset() },
  }));
  readonly busyId = signal('');
  readonly error = signal('');
  readonly message = problemMessage;

  async toggleBlock(user: UserProfile): Promise<void> {
    const warning = `ระงับ ${user.username}? ผู้ใช้จะเข้าสู่ระบบไม่ได้ และสินค้าของร้านจะถูกซ่อน`;
    if (!user.blocked && !confirm(warning)) {
      return;
    }
    this.busyId.set(user.id);
    this.error.set('');
    try {
      await this.api.setUserBlocked(user.id, !user.blocked);
      this.users.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busyId.set('');
    }
  }
}
