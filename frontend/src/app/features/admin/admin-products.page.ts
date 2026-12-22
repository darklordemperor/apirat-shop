import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ManagedProduct, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPriceRange } from '../../shared/format-price';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

@Component({
  selector: 'app-admin-products-page',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form class="mb-3 flex gap-2" (submit)="$event.preventDefault(); search(text.value)">
      <input
        #text
        type="search"
        class="field-input min-w-0 flex-1"
        aria-label="ค้นหาสินค้าหรือร้านค้า"
        placeholder="ค้นหาสินค้าหรือร้านค้า"
      />
      <app-shop-button type="submit" variant="secondary">ค้นหา</app-shop-button>
    </form>
    @if (error()) {
      <p class="mb-3 text-sm text-brand-pink" role="alert">{{ error() }}</p>
    }
    @if (products.error()) {
      <p class="panel text-sm text-brand-pink" role="alert">{{ message(products.error()) }}</p>
    } @else if (products.hasValue()) {
      <ul class="space-y-2">
        @for (item of products.value().items; track item.id) {
          <li class="panel flex flex-wrap items-center justify-between gap-3 text-sm">
            <div class="min-w-0">
              <p class="truncate font-semibold">{{ item.name }}</p>
              <p class="text-xs text-ink-muted">{{ item.shopName }} · {{ priceRange(item) }}</p>
              @if (item.blocked) {
                <p class="text-xs font-semibold text-brand-pink">สินค้าถูกระงับ</p>
              }
              @if (item.sellerBlocked) {
                <p class="text-xs font-semibold text-brand-pink">ผู้ขายถูกระงับ</p>
              }
            </div>
            <div class="flex items-center gap-4">
              <app-shop-button
                variant="secondary"
                [disabled]="busy()"
                (pressed)="toggleBlock(item)"
              >
                {{ item.blocked ? 'ยกเลิกระงับ' : 'ระงับ' }}
              </app-shop-button>
              <button
                type="button"
                class="font-medium text-brand-pink hover:underline disabled:opacity-50"
                [disabled]="busy()"
                (click)="remove(item)"
              >
                ลบ
              </button>
            </div>
          </li>
        } @empty {
          <li class="panel text-center text-sm text-ink-muted">ไม่พบสินค้า</li>
        }
      </ul>
      @if (products.value().totalPages > 1) {
        <div class="mt-3 flex items-center justify-center gap-3 text-sm">
          <app-shop-button
            variant="secondary"
            [disabled]="page() === 0"
            (pressed)="page.set(page() - 1)"
          >
            ก่อนหน้า
          </app-shop-button>
          <span>{{ page() + 1 }} / {{ products.value().totalPages }}</span>
          <app-shop-button
            variant="secondary"
            [disabled]="page() + 1 >= products.value().totalPages"
            (pressed)="page.set(page() + 1)"
          >
            ถัดไป
          </app-shop-button>
        </div>
      }
    } @else {
      <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
    }
  `,
})
export class AdminProductsPageComponent {
  private readonly api = inject(ShopApi);

  readonly page = signal(0);
  readonly query = signal('');
  readonly products = httpResource<Page<ManagedProduct>>(() => ({
    url: '/api/v1/admin/products',
    params: { q: this.query(), page: this.page() },
  }));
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

  toggleBlock(item: ManagedProduct): Promise<void> {
    return this.run(() => this.api.setProductBlocked(item.id, !item.blocked));
  }

  async remove(item: ManagedProduct): Promise<void> {
    if (confirm(`ลบสินค้า "${item.name}" ของร้าน ${item.shopName}?`)) {
      await this.run(() => this.api.deleteProductAsAdmin(item.id));
    }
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
