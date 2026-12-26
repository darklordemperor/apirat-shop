import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { PushSettings } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { BrowserApp, endPush } from '../../core/browser-app';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** Messages on this phone or computer while the website is closed, and the website as an app. */
@Component({
  selector: 'app-push-settings',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3' },
  template: `
    @if (state.hasValue()) {
      @switch (state.value()) {
        @case ('unsupported') {
          <p i18n class="text-ink-muted">
            เบราว์เซอร์นี้เด้งแจ้งเตือนไม่ได้ บน iPhone ให้เพิ่มเว็บนี้ไว้ที่หน้าจอโฮมก่อน แล้วเปิดจากไอคอนนั้น
          </p>
        }
        @case ('blocked') {
          <p i18n class="text-ink-muted">
            คุณเคยบล็อกการแจ้งเตือนของเว็บนี้ไว้ เปิดได้ในการตั้งค่าเว็บไซต์ของเบราว์เซอร์
          </p>
        }
        @default {
          <label class="flex items-start gap-3">
            <input
              type="checkbox"
              class="mt-1 size-4 shrink-0 accent-brand-primary"
              [checked]="state.value() === 'on'"
              [disabled]="busy()"
              (change)="change($any($event.target))"
            />
            <span i18n>เด้งแจ้งเตือนบนเครื่องนี้ แม้ปิดเว็บอยู่</span>
          </label>
        }
      }
    } @else if (!settings.error() && !state.error()) {
      <app-skeleton shape="lines" [count]="1" />
    }
    @if (error() || settings.error() || state.error()) {
      <p class="text-danger" role="alert">
        {{ error() || message(settings.error() ?? state.error()) }}
      </p>
    }
    @if (app.canInstall()) {
      <app-shop-button i18n variant="secondary" (pressed)="app.install()">
        ติดตั้งเป็นแอป
      </app-shop-button>
    }
  `,
})
export class PushSettingsComponent {
  readonly app = inject(BrowserApp);

  readonly settings = httpResource<PushSettings>(() => '/api/v1/users/me/push-subscriptions');
  readonly state = resource({
    params: () => (this.settings.hasValue() ? this.settings.value().endpoints : undefined),
    loader: ({ params }) => this.app.pushState(params),
  });
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  async change(box: HTMLInputElement): Promise<void> {
    let on = !box.checked;
    this.busy.set(true);
    this.error.set('');
    try {
      if (on) {
        await endPush();
        on = false;
      } else {
        on = await this.app.turnPushOn(this.settings.value()!.publicKey);
      }
    } catch (error) {
      // Browsers without a push service, such as some forks of Chromium, fail here
      this.error.set(
        error instanceof DOMException
          ? $localize`เบราว์เซอร์นี้เปิดการแจ้งเตือนไม่สำเร็จ`
          : problemMessage(error),
      );
    } finally {
      // For Angular nothing changes when somebody says no to the question of the browser
      box.checked = on;
      this.state.set(on ? 'on' : await this.app.pushState([]));
      this.busy.set(false);
    }
  }
}
