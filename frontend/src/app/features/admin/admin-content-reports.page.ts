import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ContentReport, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { formatDateTime } from '../../shared/format-date-time';
import { REPORT_CATEGORIES } from '../../shared/report-categories';
import { reviewerName } from '../../shared/reviewer-name';
import { ReviewPicturesComponent } from '../../shared/ui/review-pictures.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { StarsComponent } from '../../shared/ui/stars.component';
import { ReasonFormComponent } from './reason-form.component';

/** Products, reviews and questions that people reported, longest waiting first. */
@Component({
  selector: 'app-admin-content-reports-page',
  imports: [
    ReasonFormComponent,
    ReviewPicturesComponent,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
    StarsComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-3">
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }
      @if (reports.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(reports.error()) }}</p>
      } @else if (reports.hasValue()) {
        @for (report of reports.value().items; track idOf(report)) {
          <article class="panel text-sm" data-testid="content-report">
            <h2 class="font-bold break-words">
              @if (report.review) {
                <ng-container i18n>รีวิวของ </ng-container>
              } @else if (report.question) {
                <ng-container i18n>คำถามเรื่อง </ng-container>
              }
              <a [routerLink]="['/products', report.productSlug]" class="hover:underline">{{
                report.productName
              }}</a>
            </h2>
            <p i18n class="text-xs text-ink-muted">
              ร้าน {{ report.shopName }} · มีคนรายงาน {{ report.reports }} คน ครั้งแรก
              {{ dateTime(report.firstReportedAt) }}
            </p>
            @if (report.review; as review) {
              <blockquote class="mt-2 rounded-xl bg-surface-canvas px-3 py-2">
                <p class="flex flex-wrap items-baseline gap-x-2">
                  <app-stars [stars]="review.stars" />
                  <span class="font-semibold">{{ reviewerName(review.reviewerName) }}</span>
                </p>
                <p class="mt-1 break-words whitespace-pre-line">{{ review.text }}</p>
                <app-review-pictures [urls]="review.imageUrls" />
              </blockquote>
            }
            @if (report.question; as question) {
              <blockquote class="mt-2 rounded-xl bg-surface-canvas px-3 py-2">
                <p class="font-semibold">{{ reviewerName(question.customerName) }}</p>
                <p class="mt-1 break-words whitespace-pre-line">{{ question.text }}</p>
                @if (question.answer) {
                  <p i18n class="mt-2 font-semibold">คำตอบจากร้าน</p>
                  <p class="mt-1 break-words whitespace-pre-line">{{ question.answer }}</p>
                }
              </blockquote>
            }
            <ul class="mt-2 list-disc space-y-1 pl-5">
              @for (complaint of report.complaints; track $index) {
                <li class="break-words">
                  <span class="font-medium">{{ categories[complaint.category] }}</span>
                  @if (complaint.text) {
                    — {{ complaint.text }}
                  }
                </li>
              }
            </ul>

            @if (deciding()?.id === idOf(report)) {
              <app-reason-form
                class="mt-3"
                [warning]="deciding()?.remove ? warningOf(report) : dismissWarning"
                [confirmLabel]="deciding()?.remove ? removeLabel(report) : dismissLabel"
                [busy]="busy()"
                (confirmed)="decide(report, $event)"
                (cancelled)="deciding.set(null)"
              />
            } @else {
              <div class="mt-3 flex flex-wrap gap-2">
                <app-shop-button (pressed)="deciding.set({ id: idOf(report), remove: true })">
                  {{ removeLabel(report) }}
                </app-shop-button>
                <app-shop-button
                  i18n
                  variant="secondary"
                  (pressed)="deciding.set({ id: idOf(report), remove: false })"
                >
                  ไม่มีปัญหา
                </app-shop-button>
              </div>
            }
          </article>
        } @empty {
          <p i18n class="panel text-center text-sm text-ink-muted">ไม่มีเนื้อหาที่ถูกรายงาน</p>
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
export class AdminContentReportsPageComponent {
  private readonly api = inject(AdminApi);

  readonly page = signal(0);
  readonly reports = httpResource<Page<ContentReport>>(() => ({
    url: '/api/v1/admin/content-reports',
    params: { page: this.page() },
  }));
  readonly deciding = signal<{ readonly id: string; readonly remove: boolean } | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly dateTime = formatDateTime;
  readonly reviewerName = reviewerName;
  readonly categories = REPORT_CATEGORIES;
  readonly dismissWarning = $localize`ทุกอย่างอยู่เหมือนเดิม และรายงานทั้งหมดของเรื่องนี้จะถูกปิด`;
  readonly dismissLabel = $localize`ยกคำรายงาน`;

  idOf(report: ContentReport): string {
    return report.review?.id ?? report.question?.id ?? report.productId;
  }

  removeLabel(report: ContentReport): string {
    if (report.review) {
      return $localize`ลบรีวิว`;
    }
    return report.question ? $localize`ลบคำถาม` : $localize`ระงับสินค้า`;
  }

  warningOf(report: ContentReport): string {
    if (report.review) {
      return $localize`รีวิวจะหายไปถาวร และผู้เขียนต้องซื้อสินค้านี้อีกครั้งจึงจะรีวิวได้`;
    }
    return report.question
      ? $localize`คำถามและคำตอบจะหายไปถาวร`
      : $localize`ลูกค้าจะไม่เห็นสินค้านี้อีก ยกเลิกระงับได้ที่หน้าสินค้า`;
  }

  async decide(report: ContentReport, reason: string): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.decideContentReport(
        {
          productId: report.productId,
          reviewId: report.review?.id ?? null,
          questionId: report.question?.id ?? null,
        },
        this.deciding()?.remove === true,
        reason,
      );
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.deciding.set(null);
      this.reports.reload();
    }
  }
}
