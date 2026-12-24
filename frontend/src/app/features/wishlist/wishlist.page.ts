import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { Page, ProductCard } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ProductGridComponent } from '../storefront/product-grid.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-wishlist-page',
  imports: [ProductGridComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">รายการโปรด</h1>
      @if (products.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(products.error()) }}</p>
      } @else if (products.hasValue()) {
        <app-product-grid
          [products]="products.value()"
          [page]="page()"
          emptyText="ยังไม่มีสินค้าในรายการโปรด กดรูปหัวใจที่สินค้าเพื่อเก็บไว้ดูทีหลัง"
          i18n-emptyText
          (pageChange)="page.set($event)"
        />
      } @else {
        <app-skeleton shape="products" [count]="10" />
      }
    </section>
  `,
})
export class WishlistPageComponent {
  readonly page = signal(0);
  /** A product stays on the page after its heart was removed, so a slip can be undone. */
  readonly products = httpResource<Page<ProductCard>>(() => ({
    url: '/api/v1/wishlist',
    params: { page: this.page() },
  }));
  readonly message = problemMessage;
}
