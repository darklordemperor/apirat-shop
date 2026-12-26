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
import { OwnReview, Review, ReviewPage } from '../../core/api/api.models';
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

    @if (bars().length > 0) {
      <div class="mt-4 border-b border-border-subtle pb-4 text-sm">
        <ul class="max-w-sm" data-testid="star-counts">
          @for (bar of bars(); track bar.stars) {
            <li>
              <button
                type="button"
                class="flex w-full items-center gap-2 rounded-lg px-2 py-1 text-left hover:bg-surface-canvas"
                [class.bg-surface-canvas]="stars() === bar.stars"
                [attr.aria-pressed]="stars() === bar.stars"
                (click)="stars.set(stars() === bar.stars ? 0 : bar.stars)"
              >
                <span i18n class="sr-only">{{ bar.stars }} ดาว {{ bar.count }} รีวิว</span>
                <span
                  aria-hidden="true"
                  class="w-8 shrink-0"
                  [class]="stars() === bar.stars ? 'font-bold text-brand-primary' : ''"
                  >{{ bar.stars }} ★</span
                >
                <span class="h-2 flex-1 overflow-hidden rounded-full bg-border-subtle">
                  <span
                    class="block h-full rounded-full bg-brand-fill"
                    [style.width.%]="bar.percent"
                  ></span>
                </span>
                <span aria-hidden="true" class="w-10 shrink-0 text-right text-ink-muted">{{
                  bar.count
                }}</span>
              </button>
            </li>
          }
        </ul>
        <div class="mt-2 flex flex-wrap items-center gap-x-4 gap-y-2">
          @if (pictureCount() > 0) {
            <label class="flex items-center gap-2">
              <input
                type="checkbox"
                class="size-4 accent-brand-primary"
                [checked]="withPictures()"
                (change)="withPictures.set(!withPictures())"
              />
              <span i18n>มีรูป ({{ pictureCount() }})</span>
            </label>
          }
          @if (filtered()) {
            <button
              i18n
              type="button"
              class="font-medium text-brand-primary hover:underline"
              (click)="stars.set(0); withPictures.set(false)"
            >
              ดูรีวิวทั้งหมด
            </button>
          }
        </div>
      </div>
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
          @if (filtered()) {
            <li i18n class="py-3 text-ink-muted">ไม่มีรีวิวแบบที่เลือก</li>
          } @else {
            <li i18n class="py-3 text-ink-muted">ยังไม่มีรีวิว</li>
          }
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

  /** 0 for all. */
  readonly stars = linkedSignal({ source: this.productId, computation: () => 0 });
  readonly withPictures = linkedSignal({ source: this.productId, computation: () => false });
  readonly page = linkedSignal({
    source: () => [this.productId(), this.stars(), this.withPictures()],
    computation: () => 0,
  });
  readonly reviews = httpResource<ReviewPage>(() => ({
    url: `/api/v1/products/${this.productId()}/reviews`,
    params: {
      page: this.page(),
      ...(this.stars() ? { stars: this.stars() } : {}),
      ...(this.withPictures() ? { pictures: true } : {}),
    },
  }));
  /** Stays while another page or filter loads. */
  private readonly counts = linkedSignal<ReviewPage | undefined, ReviewPage | undefined>({
    source: () => (this.reviews.hasValue() ? this.reviews.value() : undefined),
    computation: (page, previous) => page ?? previous?.value,
  });
  /** From 5 stars down to 1. */
  protected readonly bars = computed(() => {
    const counts = this.counts()?.starCounts ?? [];
    const all = counts.reduce((sum, count) => sum + count, 0);
    return all === 0
      ? []
      : counts
          .map((count, index) => ({
            stars: index + 1,
            count,
            percent: Math.round((count / all) * 100),
          }))
          .reverse();
  });
  protected readonly pictureCount = computed(() => this.counts()?.pictureCount ?? 0);
  protected readonly filtered = computed(() => this.stars() > 0 || this.withPictures());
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
    this.stars.set(0);
    this.withPictures.set(false);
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
