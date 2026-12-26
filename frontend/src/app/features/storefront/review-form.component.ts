import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { OwnReview } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { shrinkPicture } from '../../shared/shrink-picture';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { MorePicturesComponent } from '../seller/more-pictures.component';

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

/** Stars, text and pictures of a customer who received the product: on its page, and on that of the order. */
@Component({
  selector: 'app-review-form',
  imports: [MorePicturesComponent, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <form class="space-y-3 text-sm" (submit)="$event.preventDefault(); save(text.value)">
      <fieldset>
        <legend class="font-semibold">
          @if (own().review) {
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
        [value]="own().review?.text ?? ''"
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
          @if (own().review) {
            <ng-container i18n>บันทึกรีวิว</ng-container>
          } @else {
            <ng-container i18n>ส่งรีวิว</ng-container>
          }
        </app-shop-button>
        @if (own().review) {
          <app-shop-button i18n variant="secondary" [disabled]="busy()" (pressed)="removeOwn()">
            ลบรีวิว
          </app-shop-button>
        }
        <span i18n class="text-xs text-ink-muted">ชื่อของคุณจะแสดงแบบย่อ</span>
      </div>
    </form>
    @if (notice()) {
      <p class="mt-2 text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
    }
    @if (error()) {
      <p class="mt-2 text-sm text-danger" role="alert">{{ error() }}</p>
    }
  `,
})
export class ReviewFormComponent {
  readonly productId = input.required<string>();
  readonly own = input.required<OwnReview>();
  /** The review is different now, so `own` has to be loaded again. */
  readonly changed = output<void>();

  private readonly api = inject(ShopApi);

  readonly stars = linkedSignal(() => this.own().review?.stars ?? 0);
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
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly allStars = STARS;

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

  /** The pictures the server has. */
  private savedPictures(): readonly string[] {
    return this.own().review?.imageUrls ?? [];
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
      this.changed.emit();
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
