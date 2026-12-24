import { isPlatformBrowser } from '@angular/common';
import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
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
import { MorePicturesComponent } from '../seller/more-pictures.component';
import { formatDateTime } from '../../shared/format-date-time';
import { reviewerName } from '../../shared/reviewer-name';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { StarsComponent } from '../../shared/ui/stars.component';
import { ReasonFormComponent } from '../admin/reason-form.component';
import { ReportContentComponent } from '../../shared/ui/report-content.component';
import { ReviewPicturesComponent } from '../../shared/ui/review-pictures.component';
import { shrinkPicture } from '../../shared/shrink-picture';

const STARS = [1, 2, 3, 4, 5];
/** As in catalog-service. */
const MAX_PICTURES = 4;
const LONGEST_SIDE = 1600;

/** One that is chosen but not sent yet has a file. Its address takes memory until it is released. */
interface ReviewPicture {
  readonly url: string;
  readonly file?: Blob;
}

interface SavedPictures {
  readonly productId: string;
  readonly urls: readonly string[];
}

/** The reviews of a product, and the form of a customer who received it. */
@Component({
  selector: 'app-product-reviews',
  imports: [
    MorePicturesComponent,
    ReasonFormComponent,
    ReportContentComponent,
    ReviewPicturesComponent,
    ShopButtonComponent,
    StarsComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <h2 i18n class="font-bold text-ink-primary">รีวิวจากผู้ซื้อ</h2>

    @if (own.hasValue()) {
      @if (own.value().allowed) {
        <form
          class="mt-3 space-y-3 border-b border-border-subtle pb-5 text-sm"
          (submit)="$event.preventDefault(); save(text.value)"
        >
          <fieldset>
            <legend class="font-semibold">
              @if (own.value().review) {
                <ng-container i18n>รีวิวของคุณ</ng-container>
              } @else {
                <ng-container i18n>ให้คะแนนสินค้านี้</ng-container>
              }
            </legend>
            <div class="mt-1 flex">
              @for (value of allStars; track value) {
                <label
                  class="cursor-pointer rounded px-1 text-3xl leading-none has-focus-visible:outline-2 has-focus-visible:outline-brand-primary"
                  [class]="value <= stars() ? 'text-brand-primary' : 'text-border-subtle'"
                >
                  <input
                    type="radio"
                    name="stars"
                    class="sr-only"
                    required
                    [value]="value"
                    [checked]="value === stars()"
                    ariaLabel="{{ value }} ดาว"
                    i18n-ariaLabel
                    (change)="stars.set(value)"
                  />
                  <span aria-hidden="true">★</span>
                </label>
              }
            </div>
          </fieldset>
          <textarea
            #text
            class="field-input"
            rows="3"
            maxlength="1000"
            aria-label="ข้อความรีวิว"
            i18n-aria-label
            placeholder="เล่าให้คนอื่นฟังว่าสินค้าเป็นอย่างไร (ไม่บังคับ)"
            i18n-placeholder
            [value]="own.value().review?.text ?? ''"
          ></textarea>
          <app-more-pictures
            [max]="maxPictures"
            [urls]="pictureUrls()"
            (added)="addPictures($event)"
            (removed)="removePicture($event)"
          >
            <p i18n class="text-xs text-ink-muted">
              แนบรูปได้สูงสุด {{ maxPictures }} รูป (ไม่บังคับ) ทุกคนจะเห็นรูปนี้
            </p>
          </app-more-pictures>
          <div class="flex flex-wrap items-center gap-2">
            <app-shop-button type="submit" [disabled]="busy()">
              @if (own.value().review) {
                <ng-container i18n>บันทึกรีวิว</ng-container>
              } @else {
                <ng-container i18n>ส่งรีวิว</ng-container>
              }
            </app-shop-button>
            @if (own.value().review) {
              <app-shop-button i18n variant="secondary" [disabled]="busy()" (pressed)="removeOwn()">
                ลบรีวิว
              </app-shop-button>
            }
            <span i18n class="text-xs text-ink-muted">ชื่อของคุณจะแสดงแบบย่อ</span>
          </div>
        </form>
      } @else {
        <p i18n class="mt-2 text-xs text-ink-muted">เขียนรีวิวได้หลังจากซื้อสินค้านี้และกดยืนยันรับของแล้ว</p>
      }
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
  readonly stars = linkedSignal(() =>
    this.own.hasValue() ? (this.own.value().review?.stars ?? 0) : 0,
  );
  readonly helped = computed(
    () => new Set(this.own.hasValue() ? this.own.value().helpfulIds : undefined),
  );
  /** What the form shows. Nothing is sent before the customer saves. */
  private readonly pictures = linkedSignal<SavedPictures, readonly ReviewPicture[]>({
    source: () => ({ productId: this.productId(), urls: this.savedPictures() }),
    computation: ({ productId, urls }, previous) => [
      ...urls.map((url) => ({ url })),
      // Those that could not be sent can be tried again
      ...(previous?.source.productId === productId
        ? previous.value.filter((picture) => picture.file)
        : []),
    ],
  });
  readonly pictureUrls = computed(() => this.pictures().map((picture) => picture.url));
  readonly maxPictures = MAX_PICTURES;
  readonly deletingId = signal('');
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly allStars = STARS;
  readonly dateTime = formatDateTime;
  readonly reviewerName = reviewerName;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.pictures().forEach(release));
  }

  async addPictures(files: readonly File[]): Promise<void> {
    this.error.set('');
    for (const file of files) {
      try {
        const picture = await shrinkPicture(file, LONGEST_SIDE);
        const added = { file: picture, url: URL.createObjectURL(picture) };
        this.pictures.update((pictures) => [...pictures, added]);
      } catch {
        this.error.set($localize`เปิดไฟล์นี้ไม่ได้ กรุณาเลือกรูปอื่น`);
      }
    }
  }

  removePicture(index: number): void {
    release(this.pictures()[index]);
    this.pictures.update((pictures) => pictures.filter((_, i) => i !== index));
  }

  async save(text: string): Promise<void> {
    if (this.stars() === 0) {
      this.error.set($localize`เลือกจำนวนดาวก่อน`);
      return;
    }
    await this.run($localize`บันทึกรีวิวแล้ว ขอบคุณ`, async () => {
      await this.api.saveReview(this.productId(), this.stars(), text.trim());
      await this.savePictures();
    });
  }

  async removeOwn(): Promise<void> {
    await this.run($localize`ลบรีวิวแล้ว`, () => this.api.deleteOwnReview(this.productId()));
  }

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

  /** The pictures the server has. */
  private savedPictures(): readonly string[] {
    return this.own.hasValue() ? (this.own.value().review?.imageUrls ?? []) : [];
  }

  private async savePictures(): Promise<void> {
    const kept = this.pictureUrls();
    try {
      for (const url of this.savedPictures().filter((saved) => !kept.includes(saved))) {
        await this.api.removeReviewPicture(this.productId(), url);
      }
      for (const picture of this.pictures()) {
        if (picture.file) {
          await this.api.addReviewPicture(this.productId(), picture.file);
          this.forgetPicture(picture);
        }
      }
    } catch (error) {
      // The review itself is saved: show what the server has, and why the rest is missing
      this.reviews.reload();
      this.own.reload();
      throw error;
    }
  }

  /** It comes back from the server with its real address. */
  private forgetPicture(picture: ReviewPicture): void {
    release(picture);
    this.pictures.update((pictures) => pictures.filter((other) => other !== picture));
  }

  private async run(notice: string, action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await action();
      this.notice.set(notice);
      this.page.set(0);
      this.reviews.reload();
      this.own.reload();
      this.changed.emit();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}

function release(picture: ReviewPicture): void {
  if (picture.file) {
    URL.revokeObjectURL(picture.url);
  }
}
