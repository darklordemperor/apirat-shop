import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MessageSettings } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { PushSettingsComponent } from './push-settings.component';

/** What to tell somebody who is not in the shop right now. Every change is saved at once. */
@Component({
  selector: 'app-message-settings',
  imports: [PushSettingsComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <details class="panel text-sm" (toggle)="opened.set(true)">
      <summary i18n class="cursor-pointer font-bold">ตั้งค่าการแจ้งเตือน</summary>
      @if (settings.hasValue()) {
        @let current = settings.value();
        <div class="mt-3 space-y-3">
          <label class="flex items-start gap-3">
            <input
              #emails
              type="checkbox"
              class="mt-1 size-4 shrink-0 accent-brand-primary"
              [checked]="current.orderEmails"
              [disabled]="busy()"
              (change)="save({ orderEmails: emails.checked, language: current.language })"
            />
            <span i18n>ส่งอีเมลเมื่อชำระเงินแล้ว ร้านส่งของ และคืนเงิน</span>
          </label>
          <label class="flex flex-wrap items-center gap-3">
            <span i18n>ภาษาของอีเมล</span>
            <select
              #language
              class="field-select w-32"
              [disabled]="busy() || !current.orderEmails"
              (change)="save({ orderEmails: current.orderEmails, language: $any(language.value) })"
            >
              <option value="th" lang="th" [selected]="current.language === 'th'">ไทย</option>
              <option value="en" lang="en" [selected]="current.language === 'en'">English</option>
            </select>
          </label>
          <p class="min-h-5" role="status">{{ notice() }}</p>
          @if (opened()) {
            <app-push-settings />
          }
        </div>
      } @else if (settings.error()) {
        <p class="mt-3 text-danger" role="alert">{{ message(settings.error()) }}</p>
      } @else {
        <app-skeleton class="mt-3" shape="lines" [count]="3" />
      }
      @if (error()) {
        <p class="mt-3 text-danger" role="alert">{{ error() }}</p>
      }
    </details>
  `,
})
export class MessageSettingsComponent {
  private readonly api = inject(ShopApi);

  readonly settings = httpResource<MessageSettings>(() => '/api/v1/users/me/message-settings');
  readonly opened = signal(false);
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;

  async save(settings: MessageSettings): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await this.api.changeMessageSettings(settings);
      this.settings.set(settings);
      this.notice.set($localize`บันทึกแล้ว`);
    } catch (error) {
      this.error.set(problemMessage(error));
      this.settings.reload();
    } finally {
      this.busy.set(false);
    }
  }
}
