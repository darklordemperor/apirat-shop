import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { StaffMembership } from '../../core/auth/auth.models';
import { AuthStore } from '../../core/auth/auth.store';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { permissionLabels } from './shop-permissions';

/** For whoever a seller wants to work for the shop. */
@Component({
  selector: 'app-staff-invitations-page',
  imports: [RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="max-w-xl space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">งานในร้าน</h1>
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }
      @if (memberships.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(memberships.error()) }}</p>
      } @else if (memberships.hasValue()) {
        <ul class="space-y-2">
          @for (item of memberships.value(); track item.id) {
            <li class="panel space-y-3 text-sm">
              <div>
                <p class="font-semibold">{{ item.shopName }}</p>
                <p i18n class="text-ink-muted">เจ้าของร้าน: {{ item.ownerName }}</p>
                <p i18n class="mt-1">สิทธิ์ที่ได้: {{ labels(item.permissions) }}</p>
              </div>
              <div class="flex flex-wrap items-center gap-4">
                @if (item.accepted) {
                  <a
                    i18n
                    routerLink="/seller"
                    class="font-semibold text-brand-primary hover:underline"
                    >ไปที่ร้าน →</a
                  >
                  <button
                    i18n
                    type="button"
                    class="font-medium text-danger hover:underline"
                    (click)="leave(item)"
                  >
                    ออกจากร้าน
                  </button>
                } @else {
                  <app-shop-button i18n [disabled]="busy()" (pressed)="accept(item)">
                    รับคำเชิญ
                  </app-shop-button>
                  <button
                    i18n
                    type="button"
                    class="font-medium text-ink-muted hover:underline"
                    (click)="leave(item)"
                  >
                    ไม่รับ
                  </button>
                }
              </div>
            </li>
          } @empty {
            <li i18n class="panel text-center text-sm text-ink-muted">ไม่มีคำเชิญจากร้านไหน</li>
          }
        </ul>
      } @else {
        <app-skeleton shape="rows" [count]="1" />
      }
    </section>
  `,
})
export class StaffInvitationsPageComponent {
  private readonly api = inject(ShopApi);
  private readonly auth = inject(AuthStore);

  readonly memberships = httpResource<readonly StaffMembership[]>(
    () => '/api/v1/staff-memberships',
  );
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly labels = permissionLabels;

  accept(item: StaffMembership): Promise<void> {
    return this.change(() => this.api.acceptStaffInvitation(item.id));
  }

  async leave(item: StaffMembership): Promise<void> {
    if (!item.accepted || confirm($localize`ออกจากร้าน ${item.shopName}?`)) {
      await this.change(() => this.api.leaveShop(item.id));
    }
  }

  private async change(send: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await send();
      this.memberships.reload();
      await this.auth.reloadMembership();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
