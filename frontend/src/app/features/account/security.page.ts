import { NgTemplateOutlet } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DOCUMENT, inject, signal } from '@angular/core';
import { Authenticator } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { formatDateTime } from '../../shared/format-date-time';
import { saveFile } from '../../shared/save-file';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { DeleteAccountComponent } from './delete-account.component';

@Component({
  selector: 'app-security-page',
  imports: [DeleteAccountComponent, NgTemplateOutlet, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">ความปลอดภัยและข้อมูลของฉัน</h1>

      <section class="panel space-y-3 text-sm" aria-labelledby="two-step">
        <h2 i18n id="two-step" class="font-bold">การยืนยันสองขั้น</h2>
        <p i18n class="text-ink-muted">
          นอกจากรหัสผ่าน ระบบจะถามรหัส 6 หลักจากแอปในโทรศัพท์ เช่น Google Authenticator
          คนที่รู้แค่รหัสผ่านจึงเข้าบัญชีไม่ได้
        </p>
        @if (authenticators.error()) {
          <p class="text-danger" role="alert">{{ message(authenticators.error()) }}</p>
        } @else if (authenticators.hasValue()) {
          @let apps = appsOf(authenticators.value());
          <p data-testid="two-step-state">
            <ng-container i18n>สถานะ: </ng-container>
            <span class="font-semibold">
              @if (apps.length > 0) {
                <ng-container i18n>เปิดอยู่</ng-container>
              } @else {
                <ng-container i18n>ปิดอยู่</ng-container>
              }
            </span>
          </p>
          @if (apps.length > 0) {
            <ng-container
              [ngTemplateOutlet]="devices"
              [ngTemplateOutletContext]="{ items: apps }"
            />
            <p i18n class="text-xs text-ink-muted">
              ถ้าเปลี่ยนโทรศัพท์ ให้เพิ่มเครื่องใหม่ก่อนลบเครื่องเก่า ถ้าเครื่องหาย ผู้ดูแลระบบปิดการยืนยันสองขั้นให้ได้
            </p>
          }
          <app-shop-button
            [variant]="apps.length > 0 ? 'secondary' : 'primary'"
            (pressed)="auth.addAuthenticator()"
          >
            @if (apps.length > 0) {
              <ng-container i18n>เพิ่มอีกเครื่อง</ng-container>
            } @else {
              <ng-container i18n>เปิดการยืนยันสองขั้น</ng-container>
            }
          </app-shop-button>
        } @else {
          <app-skeleton shape="lines" [count]="2" />
        }
      </section>

      <section class="panel space-y-3 text-sm" aria-labelledby="passkeys" data-testid="passkeys">
        <h2 i18n id="passkeys" class="font-bold">พาสคีย์</h2>
        <p i18n class="text-ink-muted">
          เข้าสู่ระบบด้วยลายนิ้วมือ ใบหน้า หรือ PIN ของเครื่อง ไม่ต้องพิมพ์รหัสผ่านหรือรหัส 6 หลัก
          และเว็บปลอมหลอกเอาไปใช้ไม่ได้ รหัสผ่านเดิมยังใช้ได้อยู่
        </p>
        @if (authenticators.hasValue()) {
          @let keys = passkeysOf(authenticators.value());
          @if (keys.length > 0) {
            <ng-container
              [ngTemplateOutlet]="devices"
              [ngTemplateOutletContext]="{ items: keys }"
            />
          }
          <app-shop-button variant="secondary" (pressed)="auth.addPasskey()">
            <ng-container i18n>เพิ่มพาสคีย์</ng-container>
          </app-shop-button>
        } @else if (!authenticators.error()) {
          <app-skeleton shape="lines" [count]="2" />
        }
      </section>

      <section class="panel space-y-3 text-sm" aria-labelledby="my-data">
        <h2 i18n id="my-data" class="font-bold">ข้อมูลของฉัน</h2>
        <p i18n class="text-ink-muted">
          ดาวน์โหลดทุกอย่างที่ร้านเก็บเกี่ยวกับคุณเป็นไฟล์เดียว: โปรไฟล์ ที่อยู่ คำสั่งซื้อ การชำระเงิน กระเป๋าเงิน รายการโปรด
          รีวิว แชต และการแจ้งเตือน
        </p>
        @if (error()) {
          <p class="text-danger" role="alert">{{ error() }}</p>
        }
        <app-shop-button i18n variant="secondary" [disabled]="busy()" (pressed)="download()">
          ดาวน์โหลดข้อมูลของฉัน
        </app-shop-button>
      </section>

      <app-delete-account />
    </section>

    <ng-template #devices let-items="items">
      <ul class="divide-y divide-border-subtle">
        @for (item of items; track item.id) {
          <li class="flex items-center justify-between gap-3 py-2">
            <div class="min-w-0">
              <p class="truncate font-medium">{{ name(item) }}</p>
              <p i18n class="text-xs text-ink-muted">เพิ่มเมื่อ {{ dateTime(item.addedAt) }}</p>
            </div>
            <button
              i18n
              type="button"
              class="shrink-0 font-medium text-danger hover:underline"
              ariaLabel="ลบ {{ name(item) }}"
              i18n-ariaLabel
              (click)="auth.removeAuthenticator(item.id)"
            >
              ลบ
            </button>
          </li>
        }
      </ul>
    </ng-template>
  `,
})
export class SecurityPageComponent {
  private readonly api = inject(ShopApi);
  private readonly document = inject(DOCUMENT);
  readonly auth = inject(AuthStore);

  readonly authenticators = httpResource<readonly Authenticator[]>(
    () => '/api/v1/users/me/authenticators',
  );
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly dateTime = formatDateTime;

  appsOf(items: readonly Authenticator[]): readonly Authenticator[] {
    return items.filter((item) => !item.passkey);
  }

  passkeysOf(items: readonly Authenticator[]): readonly Authenticator[] {
    return items.filter((item) => item.passkey);
  }

  name(item: Authenticator): string {
    return item.label || (item.passkey ? $localize`พาสคีย์` : $localize`แอปยืนยันตัวตน`);
  }

  async download(): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      const data = JSON.stringify(await this.api.myData(), null, 2);
      saveFile(
        this.document,
        new Blob([data], { type: 'application/json' }),
        'apirat-shop-my-data.json',
      );
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
