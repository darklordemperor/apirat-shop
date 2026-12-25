import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ManagedProduct, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { formatPriceRange } from '../../shared/format-price';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { ReasonFormComponent } from './reason-form.component';

@Component({
  selector: 'app-admin-products-page',
  imports: [ProductImageComponent, ReasonFormComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form class="mb-3 flex gap-2" (submit)="$event.preventDefault(); search(text.value)">
      <input
        #text
        type="search"
        class="field-input min-w-0 flex-1"
        aria-label="ค้นหาสินค้าหรือร้านค้า"
        i18n-aria-label
        placeholder="ค้นหาสินค้าหรือร้านค้า"
        i18n-placeholder
      />
      <app-shop-button i18n type="submit" variant="secondary">ค้นหา</app-shop-button>
    </form>
    @if (error()) {
      <p class="mb-3 text-sm text-danger" role="alert">{{ error() }}</p>
    }
    @if (products.error()) {
      <p class="panel text-sm text-danger" role="alert">{{ message(products.error()) }}</p>
    } @else if (products.hasValue()) {
      <ul class="space-y-2">
        @for (item of products.value().items; track item.id) {
          <li class="panel flex flex-wrap items-center gap-3 text-sm">
            <app-product-image
              class="w-14 shrink-0 text-xl"
              [name]="item.name"
              [url]="item.imageUrl"
              [lazy]="true"
            />
            <div class="min-w-0 flex-1 basis-48">
              <p class="truncate font-semibold">{{ item.name }}</p>
              <p class="text-xs text-ink-muted">{{ item.shopName }} · {{ priceRange(item) }}</p>
              @if (item.blocked) {
                <p i18n class="text-xs font-semibold text-danger">สินค้าถูกระงับ</p>
              }
              @if (item.hidden) {
                <p i18n class="text-xs text-ink-muted">ผู้ขายซ่อนไว้</p>
              }
              @if (item.sellerBlocked) {
                <p i18n class="text-xs font-semibold text-danger">ผู้ขายถูกระงับ</p>
              }
            </div>
            <div class="flex items-center gap-4">
              <app-shop-button
                variant="secondary"
                [disabled]="busy()"
                (pressed)="item.blocked ? unblock(item) : ask(item, 'block')"
              >
                @if (item.blocked) {
                  <ng-container i18n>ยกเลิกระงับ</ng-container>
                } @else {
                  <ng-container i18n>ระงับ</ng-container>
                }
              </app-shop-button>
              <button
                i18n
                type="button"
                class="font-medium text-danger hover:underline disabled:opacity-50"
                [disabled]="busy()"
                (click)="ask(item, 'delete')"
              >
                ลบ
              </button>
            </div>
            @if (asking()?.id === item.id) {
              <app-reason-form
                [warning]="texts[asking()!.action].warning"
                [confirmLabel]="texts[asking()!.action].confirm"
                [busy]="busy()"
                (confirmed)="confirmed(item, $event)"
                (cancelled)="asking.set(null)"
              />
            }
          </li>
        } @empty {
          <li i18n class="panel text-center text-sm text-ink-muted">ไม่พบสินค้า</li>
        }
      </ul>
      @if (products.value().totalPages > 1) {
        <div class="mt-3 flex items-center justify-center gap-3 text-sm">
          <app-shop-button
            i18n
            variant="secondary"
            [disabled]="page() === 0"
            (pressed)="page.set(page() - 1)"
          >
            ก่อนหน้า
          </app-shop-button>
          <span>{{ page() + 1 }} / {{ products.value().totalPages }}</span>
          <app-shop-button
            i18n
            variant="secondary"
            [disabled]="page() + 1 >= products.value().totalPages"
            (pressed)="page.set(page() + 1)"
          >
            ถัดไป
          </app-shop-button>
        </div>
      }
    } @else {
      <app-skeleton shape="rows" [count]="6" />
    }
  `,
})
export class AdminProductsPageComponent {
  private readonly api = inject(AdminApi);

  readonly page = signal(0);
  readonly query = signal('');
  readonly products = httpResource<Page<ManagedProduct>>(() => ({
    url: '/api/v1/admin/products',
    params: { q: this.query(), page: this.page() },
  }));
  readonly texts = {
    block: { warning: $localize`ลูกค้าจะไม่เห็นสินค้านี้จนกว่าจะยกเลิกระงับ`, confirm: $localize`ยืนยันระงับ` },
    delete: { warning: $localize`ลบสินค้าแล้วกู้คืนไม่ได้`, confirm: $localize`ยืนยันลบ` },
  };
  /** The product whose block or removal waits for a reason. */
  readonly asking = signal<{ readonly id: string; readonly action: 'block' | 'delete' } | null>(
    null,
  );
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  priceRange(item: ManagedProduct): string {
    return formatPriceRange(item.minPrice, item.maxPrice);
  }

  search(text: string): void {
    this.query.set(text.trim());
    this.page.set(0);
  }

  ask({ id }: ManagedProduct, action: 'block' | 'delete'): void {
    this.asking.set({ id, action });
  }

  confirmed(item: ManagedProduct, reason: string): Promise<void> {
    const deleting = this.asking()?.action === 'delete';
    return this.run(async () => {
      await (deleting
        ? this.api.deleteProductAsAdmin(item.id, reason)
        : this.api.setProductBlocked(item.id, true, reason));
      this.asking.set(null);
    });
  }

  unblock(item: ManagedProduct): Promise<void> {
    return this.run(() => this.api.setProductBlocked(item.id, false));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
      this.products.reload();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
