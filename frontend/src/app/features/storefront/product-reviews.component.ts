import { isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  PLATFORM_ID,
  signal,
} from '@angular/core';
import { OwnReview, Page, Review } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi, ownReviewUrl } from '../../core/api/shop-api';
import { AdminApi } from '../../core/api/admin-api';
import { AuthStore } from '../../core/auth/auth.store';
import { formatDateTime } from '../../shared/format-date-time';
import { reviewerName } from '../../shared/reviewer-name';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { StarsComponent } from '../../shared/ui/stars.component';
import { ReasonFormComponent } from '../admin/reason-form.component';
import { ReportContentComponent } from '../../shared/ui/report-content.component';
import { ReviewPicturesComponent } from '../../shared/ui/review-pictures.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { ReviewFormComponent } from './review-form.component';

/** The reviews of a product, and the form of a customer who received it. */
@Component({
  selector: 'app-product-reviews',
  imports: [
    ReasonFormComponent,
    ReportContentComponent,
    ReviewFormComponent,
    ReviewPicturesComponent,
    ShopButtonComponent,
    SkeletonComponent,
    StarsComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <h2 i18n class="font-bold text-ink-primary">รีวิวจากผู้ซื้อ</h2>

    @if (own.hasValue()) {
      @if (own.value().allowed) {
        <app-review-form
          class="mt-3 border-b border-border-subtle pb-5"
          [productId]="productId()"
          [own]="own.value()"
          (changed)="refresh()"
        />
      } @else {
        <p i18n class="mt-2 text-xs text-ink-muted">เขียนรีวิวได้หลังจากซื้อสินค้านี้และกดยืนยันรับของแล้ว</p>
      }
    } @else if (own.isLoading()) {
      <app-skeleton class="mt-2" shape="lines" [count]="1" />
    }
    @if (notice()) {
      <p class="mt-2 text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
    }
    @if (error()) {
      <p class="mt-2 text-sm text-danger" role="alert">{{ error() }}</p>
    }

    @if (reviews.hasValue()) {
      <ul class="divide-y divide-border-subtle text-sm">
        @for (review of reviews.value().items; track review.id) {
          <li class="py-3" data-testid="review">
            <p class="flex flex-wrap items-baseline gap-x-2">
              <app-stars [stars]="review.stars" />
              <span class="font-semibold">{{ reviewerName(review.reviewerName) }}</span>
              <span class="text-xs text-ink-muted">
                {{ dateTime(review.createdAt) }}
                @if (!(review.updatedAt === review.createdAt)) {
                  <ng-container i18n>(แก้ไขแล้ว)</ng-container>
                }
              </span>
            </p>
            @if (review.text) {
              <p class="mt-1 break-words whitespace-pre-line">{{ review.text }}</p>
            }
            <app-review-pictures [urls]="review.imageUrls" />
            @if (review.sellerReply && review.sellerRepliedAt) {
              <div class="mt-2 rounded-xl bg-surface-canvas px-3 py-2" data-testid="seller-reply">
                <p class="flex flex-wrap items-baseline gap-x-2">
                  <span i18n class="font-semibold">คำตอบจากร้าน</span>
                  <span class="text-xs text-ink-muted">{{ dateTime(review.sellerRepliedAt) }}</span>
                </p>
                <p class="mt-1 break-words whitespace-pre-line">{{ review.sellerReply }}</p>
              </div>
            }
            @if (mayVote(review)) {
              <button
                type="button"
                class="mt-2 mr-3 rounded-full border px-3 py-1 text-xs font-medium"
                [class]="
                  helped().has(review.id)
                    ? 'border-brand-primary text-brand-primary'
                    : 'border-border-subtle text-ink-muted hover:border-brand-primary'
                "
                [attr.aria-pressed]="helped().has(review.id)"
                [disabled]="busy()"
                (click)="vote(review)"
              >
                <ng-container i18n>มีประโยชน์</ng-container>
                @if (review.helpfulCount > 0) {
                  ({{ review.helpfulCount }})
                }
              </button>
            } @else if (review.helpfulCount > 0) {
              <p i18n class="mt-1 text-xs text-ink-muted">
                มีประโยชน์กับ {{ review.helpfulCount }} คน
              </p>
            }
            <app-report-content [productId]="productId()" [reviewId]="review.id" />
            @if (auth.isAdmin()) {
              @if (deletingId() === review.id) {
                <app-reason-form
                  class="mt-2"
                  warning="รีวิวจะหายไปถาวร และผู้เขียนต้องซื้อสินค้านี้อีกครั้งจึงจะรีวิวได้"
                  i18n-warning
                  confirmLabel="ลบรีวิว"
                  i18n-confirmLabel
                  [busy]="busy()"
                  (confirmed)="removeAsAdmin(review, $event)"
                  (cancelled)="deletingId.set('')"
                />
              } @else {
                <button
                  i18n
                  type="button"
                  class="mt-1 text-xs font-medium text-danger hover:underline"
                  (click)="deletingId.set(review.id)"
                >
                  ลบรีวิวนี้
                </button>
              }
            }
          </li>
        } @empty {
          <li i18n class="py-3 text-ink-muted">ยังไม่มีรีวิว</li>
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
    } @else if (reviews.error()) {
      <p i18n class="mt-2 text-sm text-ink-muted">โหลดรีวิวไม่สำเร็จ</p>
    } @else {
      <app-skeleton class="mt-4" shape="lines" [count]="3" />
    }
  `,
})
export class ProductReviewsComponent {
  readonly productId = input.required<string>();
  /** The rating of the product is different now. */
  readonly changed = output<void>();

  private readonly api = inject(ShopApi);
  private readonly adminApi = inject(AdminApi);
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  protected readonly auth = inject(AuthStore);

  readonly page = linkedSignal({ source: this.productId, computation: () => 0 });
  readonly reviews = httpResource<Page<Review>>(() => ({
    url: `/api/v1/products/${this.productId()}/reviews`,
    params: { page: this.page() },
  }));
  readonly own = httpResource<OwnReview>(() =>
    this.isBrowser && this.auth.isCustomer() ? ownReviewUrl(this.productId()) : undefined,
  );
  readonly helped = computed(
    () => new Set(this.own.hasValue() ? this.own.value().helpfulIds : undefined),
  );
  readonly deletingId = signal('');
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly dateTime = formatDateTime;
  readonly reviewerName = reviewerName;

  async removeAsAdmin(review: Review, reason: string): Promise<void> {
    await this.run($localize`ลบรีวิวแล้ว`, () => this.adminApi.deleteReviewAsAdmin(review.id, reason));
    this.deletingId.set('');
  }

  /** The shop's own people are told by the server that they may not. */
  mayVote(review: Review): boolean {
    return this.own.hasValue() && this.own.value().review?.id !== review.id;
  }

  /** The order stays until the reviews are loaded again: nothing should move under the finger. */
  async vote(review: Review): Promise<void> {
    const helpful = !this.helped().has(review.id);
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.setReviewHelpful(this.productId(), review.id, helpful);
      this.own.update(
        (own) =>
          own && {
            ...own,
            helpfulIds: helpful
              ? [...own.helpfulIds, review.id]
              : own.helpfulIds.filter((id) => id !== review.id),
          },
      );
      this.reviews.update(
        (page) =>
          page && {
            ...page,
            items: page.items.map((item) =>
              item.id === review.id
                ? { ...item, helpfulCount: item.helpfulCount + (helpful ? 1 : -1) }
                : item,
            ),
          },
      );
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected refresh(): void {
    this.page.set(0);
    this.reviews.reload();
    this.own.reload();
    this.changed.emit();
  }

  private async run(notice: string, action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await action();
      this.notice.set(notice);
      this.refresh();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
