import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { OrderDetail } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { OrderItemReviewComponent } from './order-item-review.component';
import { keptProducts } from './order-status';

/** Opens after the customer confirmed that the order arrived, and later from the list of orders. */
@Component({
  selector: 'app-order-review-page',
  imports: [OrderItemReviewComponent, RouterLink, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'mx-auto block max-w-2xl space-y-4' },
  template: `
    <a i18n routerLink="/orders" class="text-sm font-medium text-brand-primary hover:underline">
      ← คำสั่งซื้อของฉัน
    </a>
    <header>
      <h1 i18n class="text-xl font-bold text-ink-primary">รีวิวสินค้าที่ได้รับ</h1>
      <p i18n class="mt-1 text-sm text-ink-muted">
        ให้ดาวและเล่าให้คนอื่นฟังว่าสินค้าเป็นอย่างไร รีวิวจะแสดงในหน้าสินค้า ข้ามไปก่อนแล้วกลับมาเขียนทีหลังได้
      </p>
    </header>
    @if (detail.error(); as problem) {
      <p class="panel text-sm text-danger" role="alert">{{ message(problem) }}</p>
    } @else if (!detail.hasValue()) {
      <app-skeleton shape="orders" [count]="1" />
    } @else if (detail.value().order.status !== 'COMPLETED') {
      <p i18n class="panel text-sm">รีวิวได้หลังจากยืนยันรับสินค้าแล้ว</p>
    } @else {
      @for (item of products(); track item.productSlug) {
        <app-order-item-review [item]="item" />
      }
    }
  `,
})
export class OrderReviewPageComponent {
  private readonly id = encodeURIComponent(
    inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '',
  );

  readonly detail = httpResource<OrderDetail>(() => `/api/v1/orders/${this.id}`);
  readonly products = computed(() =>
    this.detail.hasValue() ? keptProducts(this.detail.value().order) : [],
  );
  readonly message = problemMessage;
}
