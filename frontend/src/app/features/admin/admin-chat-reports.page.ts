import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ChatMessage, ChatReport, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { ReasonFormComponent } from './reason-form.component';

/** As many as the backend sends at once. */
const MESSAGES_AT_ONCE = 50;

/** Chats that a customer or a shop reported, longest waiting first. Admins can read no others. */
@Component({
  selector: 'app-admin-chat-reports-page',
  imports: [ReasonFormComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-3">
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }
      @if (reports.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(reports.error()) }}</p>
      } @else if (reports.hasValue()) {
        @for (report of reports.value().items; track report.id) {
          <article class="panel text-sm" data-testid="chat-report">
            <h2 class="font-bold break-words">{{ report.shopName }} – {{ report.customerName }}</h2>
            <p class="text-xs text-ink-muted">
              @if (report.byShop) {
                <ng-container i18n>ร้านเป็นผู้รายงาน</ng-container>
              } @else {
                <ng-container i18n>ลูกค้าเป็นผู้รายงาน</ng-container>
              }
              · {{ dateTime(report.createdAt) }}
            </p>
            <p i18n class="mt-2 break-words">เหตุผล: {{ report.reason }}</p>

            @if (reading() === report.id) {
              <div
                class="mt-3 max-h-96 space-y-3 overflow-y-auto rounded-xl border border-border-subtle p-3"
                role="log"
                tabindex="0"
                aria-label="ข้อความ"
                i18n-aria-label
              >
                @if (hasOlder()) {
                  <button
                    i18n
                    type="button"
                    class="mx-auto block py-1 font-medium text-brand-primary hover:underline"
                    (click)="loadOlder(report)"
                  >
                    ดูข้อความก่อนหน้า
                  </button>
                }
                @for (item of messages(); track item.id) {
                  <div data-testid="reported-message">
                    <p class="text-xs text-ink-muted">
                      <span class="font-semibold">{{
                        item.fromShop ? report.shopName : report.customerName
                      }}</span>
                      · {{ dateTime(item.sentAt) }}
                    </p>
                    @if (item.productName) {
                      <p class="text-xs font-semibold">{{ item.productName }}</p>
                    }
                    <p class="break-words whitespace-pre-line">{{ item.text }}</p>
                    @if (item.pictureId) {
                      <a
                        [href]="pictureUrl(report, item.pictureId)"
                        target="_blank"
                        class="block w-fit"
                      >
                        <img
                          [src]="pictureUrl(report, item.pictureId)"
                          alt="รูปภาพ เปิดดูขนาดเต็ม"
                          i18n-alt
                          class="h-48 max-w-full rounded-lg object-contain"
                        />
                      </a>
                    }
                  </div>
                }
              </div>
            }

            @if (deciding()?.id === report.id) {
              <app-reason-form
                class="mt-3"
                [warning]="deciding()?.close ? closeWarning : dismissWarning"
                [confirmLabel]="deciding()?.close ? closeLabel : dismissLabel"
                [busy]="busy()"
                (confirmed)="decide(report, $event)"
                (cancelled)="deciding.set(null)"
              />
            } @else {
              <div class="mt-3 flex flex-wrap gap-2">
                @if (reading() !== report.id) {
                  <app-shop-button i18n variant="secondary" (pressed)="read(report)">
                    อ่านแชต
                  </app-shop-button>
                }
                <app-shop-button i18n (pressed)="deciding.set({ id: report.id, close: true })">
                  ปิดแชตนี้
                </app-shop-button>
                <app-shop-button
                  i18n
                  variant="secondary"
                  (pressed)="deciding.set({ id: report.id, close: false })"
                >
                  ไม่มีปัญหา
                </app-shop-button>
              </div>
            }
          </article>
        } @empty {
          <p i18n class="panel text-center text-sm text-ink-muted">ไม่มีแชตที่ถูกรายงาน</p>
        }
        @if (reports.value().totalPages > 1 || page() > 0) {
          <div class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ reports.value().totalPages }}</span>
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() + 1 >= reports.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
      } @else {
        <app-skeleton shape="rows" [count]="3" />
      }
    </div>
  `,
})
export class AdminChatReportsPageComponent {
  private readonly api = inject(AdminApi);

  readonly page = signal(0);
  readonly reports = httpResource<Page<ChatReport>>(() => ({
    url: '/api/v1/admin/chat-reports',
    params: { page: this.page() },
  }));
  /** The id of the report whose chat is shown. */
  readonly reading = signal('');
  readonly messages = signal<readonly ChatMessage[]>([]);
  readonly hasOlder = signal(false);
  readonly deciding = signal<{ readonly id: string; readonly close: boolean } | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly dateTime = formatDateTime;
  readonly closeWarning = $localize`ลูกค้าและร้านจะส่งข้อความในแชตนี้ไม่ได้อีก แต่ยังอ่านของเดิมได้ เปิดใหม่ไม่ได้`;
  readonly closeLabel = $localize`ปิดแชต`;
  readonly dismissWarning = $localize`แชตใช้ต่อได้ตามปกติ และผู้ดูแลระบบจะอ่านแชตนี้ไม่ได้อีก`;
  readonly dismissLabel = $localize`ยกคำรายงาน`;

  pictureUrl(report: ChatReport, pictureId: string): string {
    return `/api/v1/admin/chat-reports/${report.id}/pictures/${pictureId}`;
  }

  async read(report: ChatReport): Promise<void> {
    await this.try(async () => {
      const messages = await this.api.reportedMessages(report.id);
      this.messages.set(messages);
      this.hasOlder.set(messages.length === MESSAGES_AT_ONCE);
      this.reading.set(report.id);
    });
  }

  async loadOlder(report: ChatReport): Promise<void> {
    await this.try(async () => {
      const older = await this.api.reportedMessages(report.id, this.messages()[0].id);
      this.messages.update((known) => [...older, ...known]);
      this.hasOlder.set(older.length === MESSAGES_AT_ONCE);
    });
  }

  async decide(report: ChatReport, reason: string): Promise<void> {
    await this.try(() =>
      this.api.decideChatReport(report.id, this.deciding()?.close === true, reason),
    );
    this.deciding.set(null);
    this.reading.set('');
    this.reports.reload();
  }

  private async try(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
