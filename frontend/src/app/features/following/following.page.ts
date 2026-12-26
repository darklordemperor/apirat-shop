import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Page, ProductCard } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { FollowingStore } from '../../core/following.store';
import { FollowButtonComponent } from '../../shared/ui/follow-button.component';
import { MallBadgeComponent } from '../../shared/ui/mall-badge.component';
import { ProductGridComponent } from '../storefront/product-grid.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

@Component({
  selector: 'app-following-page',
  imports: [
    FollowButtonComponent,
    MallBadgeComponent,
    ProductGridComponent,
    RouterLink,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <h1 i18n class="text-xl font-bold text-ink-primary">ร้านที่ติดตาม</h1>
      @if (following.error()) {
        <p class="text-sm text-danger" role="alert">{{ following.error() }}</p>
      }
      @if (following.shops(); as shops) {
        <ul class="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
          @for (shop of shops; track shop.id) {
            <li class="panel flex items-center justify-between gap-3">
              <a
                [routerLink]="['/shops', shop.id]"
                class="min-w-0 truncate font-semibold hover:underline"
              >
                {{ shop.name }}
                @if (shop.mall) {
                  <app-mall-badge class="ml-1" />
                }
              </a>
              <app-follow-button class="shrink-0" [shop]="shop" />
            </li>
          } @empty {
            <li i18n class="panel text-sm text-ink-muted sm:col-span-2 lg:col-span-3">
              ยังไม่ได้ติดตามร้านไหน กดติดตามที่หน้าร้านเพื่อรู้ก่อนใครเมื่อมีสินค้าใหม่หรือ Flash Sale
            </li>
          }
        </ul>
      }
      @if (products.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(products.error()) }}</p>
      } @else if (products.hasValue()) {
        @if (products.value().totalItems > 0) {
          <h2 i18n class="font-bold">สินค้าใหม่จากร้านที่ติดตาม</h2>
          <app-product-grid
            emptyText=""
            [products]="products.value()"
            [page]="page()"
            (pageChange)="page.set($event)"
          />
        }
      } @else {
        <app-skeleton shape="products" [count]="10" />
      }
    </section>
  `,
})
export class FollowingPageComponent {
  protected readonly following = inject(FollowingStore);
  readonly page = signal(0);
  readonly products = httpResource<Page<ProductCard>>(() => ({
    url: '/api/v1/followed-shops/products',
    params: { page: this.page() },
  }));
  readonly message = problemMessage;
}
