import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ShopStaff } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { ShopPermission } from '../../core/auth/auth.models';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { PermissionPickerComponent } from './permission-picker.component';
import { permissionLabels } from './shop-permissions';

@Component({
  selector: 'app-shop-staff-page',
  imports: [PermissionPickerComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="max-w-2xl space-y-4">
      <div>
        <h1 i18n class="text-xl font-bold text-ink-primary">พนักงานร้าน</h1>
        <p i18n class="mt-1 text-sm text-ink-muted">
          พนักงานใช้บัญชีของตัวเอง และทำได้เฉพาะเรื่องที่คุณเลือกให้ เงินของร้าน ค่าจัดส่ง ข้อมูลร้าน
          และรายชื่อพนักงานเป็นของเจ้าของร้านเท่านั้น
        </p>
      </div>

      @if (notice()) {
        <p class="text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }

      <form class="panel space-y-4" (submit)="$event.preventDefault(); invite()">
        <h2 i18n class="font-bold">ชวนพนักงาน</h2>
        <label class="block text-sm font-medium">
          <ng-container i18n>ชื่อผู้ใช้ </ng-container>
          <input
            class="field-input mt-1"
            maxlength="255"
            autocomplete="off"
            autocapitalize="none"
            [value]="username()"
            (input)="username.set($any($event.target).value)"
          />
        </label>
        <app-permission-picker label="สิทธิ์ของพนักงานใหม่" i18n-label [(chosen)]="permissions" />
        <app-shop-button i18n type="submit" [disabled]="busy()">ส่งคำเชิญ</app-shop-button>
      </form>

      @if (staff.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(staff.error()) }}</p>
      } @else if (staff.hasValue()) {
        <ul class="space-y-2">
          @for (person of staff.value(); track person.id) {
            <li class="panel space-y-3 text-sm">
              <div class="flex flex-wrap items-center justify-between gap-3">
                <div class="min-w-0">
                  <p class="font-semibold">
                    {{ person.displayName }}
                    <span class="font-normal text-ink-muted">({{ person.username }})</span>
                  </p>
                  <p class="text-xs text-ink-muted">
                    @if (!person.accepted) {
                      <span i18n class="font-semibold text-ink-primary">รอตอบรับ ·</span>
                    }
                    {{ labels(person.permissions) }}
                  </p>
                </div>
                <div class="flex items-center gap-4 font-medium">
                  <button
                    i18n
                    type="button"
                    class="text-brand-primary hover:underline"
                    [attr.aria-expanded]="editing() === person.id"
                    ariaLabel="แก้สิทธิ์ของ {{ person.username }}"
                    i18n-ariaLabel
                    (click)="edit(person)"
                  >
                    แก้สิทธิ์
                  </button>
                  <button
                    i18n
                    type="button"
                    class="border-l border-border-subtle pl-4 text-danger hover:underline"
                    ariaLabel="นำออก {{ person.username }}"
                    i18n-ariaLabel
                    (click)="remove(person)"
                  >
                    นำออก
                  </button>
                </div>
              </div>
              @if (editing() === person.id) {
                <app-permission-picker
                  label="สิทธิ์ของ {{ person.username }}"
                  i18n-label
                  [(chosen)]="edited"
                />
                <app-shop-button i18n [disabled]="busy()" (pressed)="saveEdit(person)">
                  บันทึกสิทธิ์
                </app-shop-button>
              }
            </li>
          } @empty {
            <li i18n class="panel text-center text-sm text-ink-muted">ยังไม่มีพนักงาน</li>
          }
        </ul>
      } @else {
        <app-skeleton shape="rows" [count]="2" />
      }
    </section>
  `,
})
export class ShopStaffPageComponent {
  private readonly api = inject(SellerApi);

  readonly staff = httpResource<readonly ShopStaff[]>(() => '/api/v1/seller/staff');
  readonly username = signal('');
  readonly permissions = signal<readonly ShopPermission[]>([]);
  readonly editing = signal<string | null>(null);
  readonly edited = signal<readonly ShopPermission[]>([]);
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;
  readonly labels = permissionLabels;

  async invite(): Promise<void> {
    const username = this.username().trim();
    if (!username) {
      this.fail($localize`กรอกชื่อผู้ใช้`);
      return;
    }
    if (await this.save(this.permissions(), (chosen) => this.api.inviteStaff(username, chosen))) {
      this.username.set('');
      this.permissions.set([]);
      this.notice.set($localize`ส่งคำเชิญให้ ${username} แล้ว เริ่มทำงานได้เมื่ออีกฝ่ายตอบรับ`);
    }
  }

  edit(person: ShopStaff): void {
    this.editing.update((id) => (id === person.id ? null : person.id));
    this.edited.set(person.permissions);
  }

  async saveEdit(person: ShopStaff): Promise<void> {
    if (await this.save(this.edited(), (chosen) => this.api.changeStaff(person.id, chosen))) {
      this.editing.set(null);
      this.notice.set($localize`บันทึกสิทธิ์ของ ${person.username} แล้ว`);
    }
  }

  async remove(person: ShopStaff): Promise<void> {
    if (
      confirm($localize`นำ ${person.username} ออกจากร้าน?`) &&
      (await this.save(person.permissions, () => this.api.removeStaff(person.id)))
    ) {
      this.notice.set($localize`นำ ${person.username} ออกจากร้านแล้ว`);
    }
  }

  private async save(
    permissions: readonly ShopPermission[],
    send: (permissions: readonly ShopPermission[]) => Promise<unknown>,
  ): Promise<boolean> {
    if (permissions.length === 0) {
      this.fail($localize`เลือกสิทธิ์อย่างน้อยหนึ่งอย่าง`);
      return false;
    }
    this.fail('');
    this.busy.set(true);
    try {
      await send(permissions);
      this.staff.reload();
      return true;
    } catch (error) {
      this.fail(problemMessage(error));
      return false;
    } finally {
      this.busy.set(false);
    }
  }

  private fail(message: string): void {
    this.notice.set('');
    this.error.set(message);
  }
}
