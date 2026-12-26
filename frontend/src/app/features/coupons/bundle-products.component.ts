import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, input, model, signal } from '@angular/core';
import { Page, ProductCard } from '../../core/api/api.models';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

type Picked = Pick<ProductCard, 'id' | 'name' | 'imageUrl'>;

/** Picks products of one shop, up to `max`. */
@Component({
  selector: 'app-bundle-products',
  imports: [ProductImageComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-2' },
  template: `
    @if (picked().length > 0) {
      <ul class="flex flex-wrap gap-2" data-testid="picked-products">
        @for (item of picked(); track item.id) {
          <li class="flex items-center gap-2 rounded-xl border border-border-subtle py-1 pr-3 pl-1">
            <app-product-image class="w-8 text-sm" name="" [url]="item.imageUrl" />
            <span class="line-clamp-1 max-w-48">{{ item.name }}</span>
            <button
              i18n
              type="button"
              class="font-medium text-danger hover:underline"
              ariaLabel="เอาออก: {{ item.name }}"
              i18n-ariaLabel
              (click)="remove(item)"
            >
              เอาออก
            </button>
          </li>
        }
      </ul>
    }
    <label class="block font-medium">
      <ng-container i18n>ค้นหาสินค้าของร้านแล้วกดเลือก </ng-container>
      <input
        type="search"
        class="field-input mt-1"
        maxlength="100"
        [value]="query()"
        (change)="query.set($any($event.target).value)"
        (keydown.enter)="$event.preventDefault(); query.set($any($event.target).value)"
      />
    </label>
    @if (found.hasValue()) {
      <ul class="max-h-56 divide-y divide-border-subtle overflow-y-auto">
        @for (item of offers(); track item.id) {
          <li class="flex items-center gap-2 py-1.5" data-testid="product-offer">
            <app-product-image class="w-8 text-sm" name="" [url]="item.imageUrl" [lazy]="true" />
            <span class="min-w-0 flex-1 truncate">{{ item.name }}</span>
            <button
              i18n
              type="button"
              class="font-medium text-brand-primary hover:underline disabled:opacity-50"
              ariaLabel="เลือก {{ item.name }}"
              i18n-ariaLabel
              [disabled]="picked().length >= max()"
              (click)="add(item)"
            >
              เลือก
            </button>
          </li>
        } @empty {
          <li i18n class="py-1.5 text-ink-muted">ไม่พบสินค้า</li>
        }
      </ul>
    } @else if (found.isLoading()) {
      <app-skeleton class="py-1.5" shape="lines" [count]="4" />
    }
  `,
})
export class BundleProductsComponent {
  readonly shopId = input.required<string>();
  readonly max = input.required<number>();
  readonly picked = model.required<readonly Picked[]>();

  readonly query = signal('');
  /** What customers can buy; an error shows nothing to pick from. */
  readonly found = httpResource<Page<ProductCard>>(() => ({
    url: '/api/v1/products',
    params: { shopId: this.shopId(), q: this.query().trim(), size: 20 },
  }));
  readonly offers = computed(() =>
    this.found.hasValue()
      ? this.found.value().items.filter((item) => !this.picked().some(({ id }) => id === item.id))
      : [],
  );

  add({ id, name, imageUrl }: ProductCard): void {
    this.picked.update((picked) => [...picked, { id, name, imageUrl }]);
  }

  remove(item: Picked): void {
    this.picked.update((picked) => picked.filter(({ id }) => id !== item.id));
  }
}
