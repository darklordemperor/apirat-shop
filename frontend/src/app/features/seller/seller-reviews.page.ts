import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Page, ShopReview } from '../../core/api/api.models';
import { ReviewPicturesComponent } from '../../shared/ui/review-pictures.component';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { formatDateTime } from '../../shared/format-date-time';
import { reviewerName } from '../../shared/reviewer-name';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { StarsComponent } from '../../shared/ui/stars.component';

@Component({
  selector: 'app-seller-reviews-page',
  imports: [
    ReviewPicturesComponent,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
    StarsComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">รีวิวของร้าน</h1>
      <select
        aria-label="รีวิวที่จะแสดง"
        i18n-aria-label
        class="field-select sm:w-56"
        (change)="filter($any($event.target).value === 'unanswered')"
      >
        <option i18n value="all">รีวิวทั้งหมด</option>
        <option i18n value="unanswered">ยังไม่ได้ตอบ</option>
      </select>
      @if (notice()) {
        <p class="text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }

      @if (reviews.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(reviews.error()) }}</p>
      } @else if (reviews.hasValue()) {
        <ul class="space-y-2">
          @for (item of reviews.value().items; track item.review.id) {
            <li class="panel text-sm" data-testid="shop-review">
              <a
                [routerLink]="['/products', item.productSlug]"
                class="font-semibold text-brand-primary hover:underline"
              >
                {{ item.productName }}
              </a>
              <p class="mt-1 flex flex-wrap items-baseline gap-x-2">
                <app-stars [stars]="item.review.stars" />
                <span class="font-semibold">{{ reviewerName(item.review.reviewerName) }}</span>
                <span class="text-xs text-ink-muted">{{ dateTime(item.review.updatedAt) }}</span>
              </p>
              <p
                class="mt-1 break-words whitespace-pre-line"
                [class.text-ink-muted]="!item.review.text"
              >
                @if (item.review.text) {
                  {{ item.review.text }}
                } @else {
                  <ng-container i18n>ไม่ได้เขียนข้อความ</ng-container>
                }
              </p>
              <app-review-pictures [urls]="item.review.imageUrls" />
              @if (item.review.sellerReply && editingId() !== item.review.id) {
                <div class="mt-2 rounded-xl bg-surface-canvas px-3 py-2">
                  <p i18n class="font-semibold">คำตอบของร้าน</p>
                  <p class="mt-1 break-words whitespace-pre-line">{{ item.review.sellerReply }}</p>
                  <div class="mt-2 flex gap-4 font-medium">
                    <button
                      i18n
                      type="button"
                      class="text-brand-primary hover:underline"
                      (click)="editingId.set(item.review.id)"
                    >
                      แก้คำตอบ
                    </button>
                    <button
                      i18n
                      type="button"
                      class="text-danger hover:underline"
                      [disabled]="busy()"
                      (click)="save(item, null)"
                    >
                      ลบคำตอบ
                    </button>
                  </div>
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
                    ariaLabel="ตอบรีวิวของ {{ reviewerName(item.review.reviewerName) }}"
                    i18n-ariaLabel
                    placeholder="คำตอบจะแสดงใต้รีวิวให้ทุกคนเห็น"
                    i18n-placeholder
                    [value]="item.review.sellerReply ?? ''"
                  ></textarea>
                  <div class="flex gap-2">
                    <app-shop-button type="submit" [disabled]="busy()">
                      @if (item.review.sellerReply) {
                        <ng-container i18n>บันทึกคำตอบ</ng-container>
                      } @else {
                        <ng-container i18n>ตอบรีวิว</ng-container>
                      }
                    </app-shop-button>
                    @if (item.review.sellerReply) {
                      <app-shop-button i18n variant="secondary" (pressed)="editingId.set('')">
                        ยกเลิก
                      </app-shop-button>
                    }
                  </div>
                </form>
              }
            </li>
          } @empty {
            <li class="panel text-center text-sm text-ink-muted">
              @if (unanswered()) {
                <ng-container i18n>ตอบครบทุกรีวิวแล้ว</ng-container>
              } @else {
                <ng-container i18n>ยังไม่มีรีวิว</ng-container>
              }
            </li>
          }
        </ul>
        @if (reviews.value().totalPages > 1) {
          <div class="flex items-center justify-center gap-3 text-sm">
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() === 0"
              (pressed)="page.set(page() - 1)"
            >
              ก่อนหน้า
            </app-shop-button>
            <span>{{ page() + 1 }} / {{ reviews.value().totalPages }}</span>
            <app-shop-button
              i18n
              variant="secondary"
              [disabled]="page() + 1 >= reviews.value().totalPages"
              (pressed)="page.set(page() + 1)"
            >
              ถัดไป
            </app-shop-button>
          </div>
        }
      } @else {
        <app-skeleton shape="rows" [count]="4" />
      }
    </section>
  `,
})
export class SellerReviewsPageComponent {
  private readonly api = inject(SellerApi);

  readonly unanswered = signal(false);
  readonly page = signal(0);
  readonly reviews = httpResource<Page<ShopReview>>(() => ({
    url: '/api/v1/seller/reviews',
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

  /** Null takes the reply away. */
  async save(item: ShopReview, text: string | null): Promise<void> {
    const reply = text?.trim();
    if (reply === '') {
      this.error.set($localize`เขียนคำตอบก่อน`);
      return;
    }
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await this.api.replyToReview(item.review.id, reply ?? null);
      this.notice.set(reply ? $localize`ตอบรีวิวแล้ว ลูกค้าจะได้รับแจ้งเตือน` : $localize`ลบคำตอบแล้ว`);
      this.editingId.set('');
      // The last one of a page may leave the list of unanswered reviews
      this.page.set(0);
      this.reviews.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
