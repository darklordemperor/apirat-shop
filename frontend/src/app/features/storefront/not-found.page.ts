import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** app.routes.server.ts answers with status 404. */
@Component({
  selector: 'app-not-found-page',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="panel mx-auto max-w-md text-center">
      <p class="text-4xl font-bold text-brand-primary" aria-hidden="true">404</p>
      <h1 i18n class="mt-2 text-lg font-bold">ไม่พบหน้านี้</h1>
      <p i18n class="mt-2 text-sm text-ink-muted">ลิงก์อาจพิมพ์ผิด หรือหน้านี้ถูกย้ายไปแล้ว</p>
      <a
        i18n
        routerLink="/"
        class="mt-5 inline-block text-sm font-medium text-brand-primary hover:underline"
      >
        กลับหน้าแรก
      </a>
    </div>
  `,
})
export class NotFoundPageComponent {}
