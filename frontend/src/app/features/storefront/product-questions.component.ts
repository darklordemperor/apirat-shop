import { isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  linkedSignal,
  PLATFORM_ID,
  signal,
} from '@angular/core';
import { Page, Question } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { formatDateTime } from '../../shared/format-date-time';
import { reviewerName } from '../../shared/reviewer-name';
import { ReportContentComponent } from '../../shared/ui/report-content.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** What others asked about a product, with the answers of the shop, and a form to ask more. */
@Component({
  selector: 'app-product-questions',
  imports: [ReportContentComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block text-sm', 'data-testid': 'product-questions' },
  template: `
    <h2 i18n class="text-base font-bold text-ink-primary">ถามและตอบ</h2>
    @if (!auth.isAuthenticated()) {
      <button
        i18n
        type="button"
        class="mt-2 font-medium text-brand-primary hover:underline"
        (click)="auth.loginWithKeycloak()"
      >
        เข้าสู่ระบบเพื่อถามร้าน
      </button>
    } @else if (auth.isCustomer()) {
      <form class="mt-2 space-y-2" (submit)="$event.preventDefault(); ask(text)">
        <textarea
          #text
          class="field-input"
          rows="2"
          maxlength="500"
          required
          aria-label="คำถามของคุณ"
          i18n-aria-label
          placeholder="อยากรู้อะไรเกี่ยวกับสินค้านี้"
          i18n-placeholder
        ></textarea>
        <div class="flex flex-wrap items-center gap-2">
          <app-shop-button i18n type="submit" [disabled]="busy()">ส่งคำถาม</app-shop-button>
          <span i18n class="text-xs text-ink-muted">
            ทุกคนจะเห็นคำถามเมื่อร้านตอบ โดยชื่อของคุณจะแสดงแบบย่อ
          </span>
        </div>
      </form>
    }
    @if (notice()) {
      <p class="mt-2 font-medium text-brand-primary" role="status">{{ notice() }}</p>
    }
    @if (error()) {
      <p class="mt-2 text-danger" role="alert">{{ error() }}</p>
    }

    @if (waiting.hasValue() && waiting.value().length > 0) {
      <h3 i18n class="mt-4 font-semibold">คำถามของคุณที่รอคำตอบ</h3>
      <ul class="divide-y divide-border-subtle">
        @for (question of waiting.value(); track question.id) {
          <li class="flex items-start justify-between gap-3 py-2" data-testid="waiting-question">
            <p class="min-w-0 break-words whitespace-pre-line">{{ question.text }}</p>
            <button
              type="button"
              class="shrink-0 font-medium text-danger hover:underline"
              ariaLabel="ลบคำถาม {{ question.text }}"
              i18n-ariaLabel
              [disabled]="busy()"
              (click)="remove(question)"
            >
              <ng-container i18n>ลบ</ng-container>
            </button>
          </li>
        }
      </ul>
    }

    @if (questions.hasValue()) {
      <ul class="mt-2 divide-y divide-border-subtle">
        @for (question of questions.value().items; track question.id) {
          <li class="py-3" data-testid="question">
            <p class="font-semibold break-words whitespace-pre-line">{{ question.text }}</p>
            <p class="text-xs text-ink-muted">
              {{ reviewerName(question.customerName) }} · {{ dateTime(question.askedAt) }}
            </p>
            <div class="mt-2 rounded-xl bg-surface-canvas px-3 py-2">
              <p i18n class="font-semibold">คำตอบจากร้าน</p>
              <p class="mt-1 break-words whitespace-pre-line">{{ question.answer }}</p>
            </div>
            <app-report-content class="mt-1" [productId]="productId()" [questionId]="question.id" />
          </li>
        } @empty {
          <li i18n class="py-3 text-ink-muted">ยังไม่มีคำถาม</li>
        }
      </ul>
      @if (questions.value().totalPages > 1) {
        <div class="flex items-center justify-center gap-3">
          <app-shop-button
            i18n
            variant="secondary"
            [disabled]="page() === 0"
            (pressed)="page.set(page() - 1)"
          >
            ก่อนหน้า
          </app-shop-button>
          <span>{{ page() + 1 }} / {{ questions.value().totalPages }}</span>
          <app-shop-button
            i18n
            variant="secondary"
            [disabled]="page() + 1 >= questions.value().totalPages"
            (pressed)="page.set(page() + 1)"
          >
            ถัดไป
          </app-shop-button>
        </div>
      }
    } @else if (questions.error()) {
      <p i18n class="mt-2 text-ink-muted">โหลดคำถามไม่สำเร็จ</p>
    } @else {
      <app-skeleton class="mt-4" shape="lines" [count]="3" />
    }
  `,
})
export class ProductQuestionsComponent {
  readonly productId = input.required<string>();

  private readonly api = inject(ShopApi);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  protected readonly auth = inject(AuthStore);

  readonly page = linkedSignal({ source: this.productId, computation: () => 0 });
  readonly questions = httpResource<Page<Question>>(() => ({
    url: `/api/v1/products/${this.productId()}/questions`,
    params: { page: this.page() },
  }));
  /** Those of the customer. Nobody else sees them yet. */
  readonly waiting = httpResource<readonly Question[]>(() =>
    this.isBrowser && this.auth.isCustomer()
      ? `/api/v1/products/${this.productId()}/questions/mine`
      : undefined,
  );
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly dateTime = formatDateTime;
  readonly reviewerName = reviewerName;

  async ask(field: HTMLTextAreaElement): Promise<void> {
    const text = field.value.trim();
    if (!text) {
      this.error.set($localize`เขียนคำถามก่อน`);
      return;
    }
    await this.run($localize`ส่งคำถามแล้ว เราจะแจ้งเตือนเมื่อร้านตอบ`, async () => {
      await this.api.askQuestion(this.productId(), text);
      field.value = '';
    });
  }

  async remove(question: Question): Promise<void> {
    await this.run($localize`ลบคำถามแล้ว`, () =>
      this.api.deleteQuestion(this.productId(), question.id),
    );
  }

  private async run(notice: string, action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await action();
      this.notice.set(notice);
      this.waiting.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
