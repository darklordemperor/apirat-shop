import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Page, ShopQuestion } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { formatDateTime } from '../../shared/format-date-time';
import { reviewerName } from '../../shared/reviewer-name';
import { ReportContentComponent } from '../../shared/ui/report-content.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** What customers ask about the products of the shop. Everybody sees a question with its answer. */
@Component({
  selector: 'app-seller-questions-page',
  imports: [ReportContentComponent, RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">คำถามเรื่องสินค้า</h1>
      <select
        aria-label="คำถามที่จะแสดง"
        i18n-aria-label
        class="field-select sm:w-56"
        (change)="filter($any($event.target).value === 'unanswered')"
      >
        <option i18n value="all">คำถามทั้งหมด</option>
        <option i18n value="unanswered">ยังไม่ได้ตอบ</option>
      </select>
      @if (notice()) {
        <p class="text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }

      @if (questions.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(questions.error()) }}</p>
      } @else if (questions.hasValue()) {
        <ul class="space-y-2">
          @for (item of questions.value().items; track item.question.id) {
            <li class="panel text-sm" data-testid="shop-question">
              <a
                [routerLink]="['/products', item.productSlug]"
                class="font-semibold text-brand-primary hover:underline"
              >
                {{ item.productName }}
              </a>
              <p class="mt-1 flex flex-wrap items-baseline gap-x-2">
                <span class="font-semibold">{{ reviewerName(item.question.customerName) }}</span>
                <span class="text-xs text-ink-muted">{{ dateTime(item.question.askedAt) }}</span>
              </p>
              <p class="mt-1 break-words whitespace-pre-line">{{ item.question.text }}</p>
              @if (item.question.answer && editingId() !== item.question.id) {
                <div class="mt-2 rounded-xl bg-surface-canvas px-3 py-2">
                  <p i18n class="font-semibold">คำตอบของร้าน</p>
                  <p class="mt-1 break-words whitespace-pre-line">{{ item.question.answer }}</p>
                  <button
                    i18n
                    type="button"
                    class="mt-2 font-medium text-brand-primary hover:underline"
                    (click)="editingId.set(item.question.id)"
                  >
                    แก้คำตอบ
                  </button>
                </div>
              } @else {
                <form
                  class="mt-2 space-y-2"
                  (submit)="$event.preventDefault(); save(item, text.value)"
                >
                  <textarea
                    #text
                    class="field-input"
                    rows="2"
                    maxlength="1000"
                    required
                    ariaLabel="ตอบคำถามของ {{ reviewerName(item.question.customerName) }}"
                    i18n-ariaLabel
                    placeholder="ทุกคนจะเห็นคำถามพร้อมคำตอบนี้"
                    i18n-placeholder
                    [value]="item.question.answer ?? ''"
                  ></textarea>
                  <div class="flex gap-2">
                    <app-shop-button type="submit" [disabled]="busy()">
                      @if (item.question.answer) {
                        <ng-container i18n>บันทึกคำตอบ</ng-container>
                      } @else {
                        <ng-container i18n>ตอบคำถาม</ng-container>
                      }
                    </app-shop-button>
                    @if (item.question.answer) {
                      <app-shop-button i18n variant="secondary" (pressed)="editingId.set('')">
                        ยกเลิก
                      </app-shop-button>
                    }
                  </div>
                </form>
              }
              <app-report-content
                class="mt-1"
                [productId]="item.productId"
                [questionId]="item.question.id"
              />
            </li>
          } @empty {
            <li class="panel text-center text-sm text-ink-muted">
              @if (unanswered()) {
                <ng-container i18n>ตอบครบทุกคำถามแล้ว</ng-container>
              } @else {
                <ng-container i18n>ยังไม่มีคำถาม</ng-container>
              }
            </li>
          }
        </ul>
        @if (questions.value().totalPages > 1) {
          <div class="flex items-center justify-center gap-3 text-sm">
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
      } @else {
        <app-skeleton shape="rows" [count]="3" />
      }
    </section>
  `,
})
export class SellerQuestionsPageComponent {
  private readonly api = inject(SellerApi);

  readonly unanswered = signal(false);
  readonly page = signal(0);
  readonly questions = httpResource<Page<ShopQuestion>>(() => ({
    url: '/api/v1/seller/questions',
    params: { unanswered: this.unanswered(), page: this.page() },
  }));
  readonly editingId = signal('');
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;
  readonly reviewerName = reviewerName;
  readonly dateTime = formatDateTime;

  filter(unanswered: boolean): void {
    this.unanswered.set(unanswered);
    this.page.set(0);
  }

  async save(item: ShopQuestion, text: string): Promise<void> {
    const answer = text.trim();
    if (!answer) {
      this.error.set($localize`เขียนคำตอบก่อน`);
      return;
    }
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await this.api.answerQuestion(item.question.id, answer);
      this.notice.set($localize`บันทึกคำตอบแล้ว ทุกคนเห็นได้ที่หน้าสินค้า`);
      this.editingId.set('');
      // The last one of a page may leave the list of unanswered questions
      this.page.set(0);
      this.questions.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
