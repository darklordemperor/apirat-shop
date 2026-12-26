import { HttpErrorResponse, httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, effect, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { OrderItem, OwnReview, ProductDetail } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ownReviewUrl } from '../../core/api/shop-api';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { ReviewFormComponent } from '../storefront/review-form.component';

const POLL_MS = 1500;
const MAX_POLLS = 14;

/** One product of a completed order, and the review of it. */
@Component({
  selector: 'app-order-item-review',
  imports: [
    ProductImageComponent,
    ReviewFormComponent,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'panel block space-y-4', 'data-testid': 'item-review' },
  template: `
    <div class="flex items-center gap-3">
      <app-product-image
        class="w-16 shrink-0"
        [lazy]="true"
        [name]="item().productName"
        [url]="item().imageUrl"
      />
      <div class="min-w-0 text-sm">
        <h2 class="font-semibold break-words">{{ item().productName }}</h2>
        @if (product.hasValue()) {
          <a
            i18n
            [routerLink]="['/products', item().productSlug]"
            class="font-medium text-brand-primary hover:underline"
            >ดูหน้าสินค้า →</a
          >
        }
      </div>
    </div>
    @if (gone()) {
      <p i18n class="text-sm text-ink-muted">สินค้านี้ไม่ได้ขายแล้ว จึงรีวิวไม่ได้</p>
    } @else if (product.error() ?? own.error(); as problem) {
      <p class="text-sm text-danger" role="alert">{{ message(problem) }}</p>
      <app-shop-button i18n variant="secondary" (pressed)="retry()">ลองใหม่</app-shop-button>
    } @else if (own.hasValue() && own.value().allowed) {
      <app-review-form
        [productId]="product.value()!.id"
        [own]="own.value()"
        (changed)="own.reload()"
      />
    } @else if (!own.hasValue()) {
      <app-skeleton shape="form" [count]="2" />
    } @else if (polls() < maxPolls) {
      <p i18n class="text-sm text-ink-muted" role="status">กำลังเตรียมแบบรีวิว…</p>
    } @else {
      <p i18n class="text-sm text-ink-muted" role="status">ยังรีวิวไม่ได้ในตอนนี้ กรุณาลองใหม่อีกครั้ง</p>
      <app-shop-button i18n variant="secondary" (pressed)="retry()">ลองใหม่</app-shop-button>
    }
  `,
})
export class OrderItemReviewComponent {
  readonly item = input.required<OrderItem>();

  readonly product = httpResource<ProductDetail>(
    () => `/api/v1/products/${this.item().productSlug}`,
  );
  readonly own = httpResource<OwnReview>(() =>
    this.product.hasValue() ? ownReviewUrl(this.product.value().id) : undefined,
  );
  readonly gone = computed(() => {
    const error = this.product.error();
    return error instanceof HttpErrorResponse && error.status === 404;
  });
  readonly polls = signal(0);
  readonly maxPolls = MAX_POLLS;
  readonly message = problemMessage;

  constructor() {
    // The catalog hears a moment later that the order is completed
    effect((onCleanup) => {
      if (
        this.own.hasValue() &&
        !this.own.isLoading() &&
        !this.own.value().allowed &&
        this.polls() < MAX_POLLS
      ) {
        const timer = setTimeout(() => {
          this.polls.update((polls) => polls + 1);
          this.own.reload();
        }, POLL_MS);
        onCleanup(() => clearTimeout(timer));
      }
    });
  }

  retry(): void {
    this.polls.set(0);
    if (this.product.hasValue()) {
      this.own.reload();
    } else {
      this.product.reload();
    }
  }
}
