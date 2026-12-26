import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Page, PricedProduct, SellerVariant, StockItem } from '../../core/api/api.models';
import { codeMessage, problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** What was typed for one variant, by its id. */
interface Edit {
  readonly price?: number;
  readonly onHand?: number;
}

/** Prices and stock of many products in one table. */
@Component({
  selector: 'app-product-table-page',
  imports: [
    OnlyCharactersDirective,
    ProductImageComponent,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4 text-sm">
      <a i18n routerLink="/seller" class="font-medium text-brand-primary hover:underline">
        ← กลับ Seller Center
      </a>
      <div>
        <h1 i18n class="text-xl font-bold text-ink-primary">แก้ราคาและสต็อกในตาราง</h1>
        <p i18n class="text-ink-muted">แก้ได้หลายช่องแล้วกดบันทึกครั้งเดียว ราคาที่แก้คือราคาปกติ ไม่ใช่ราคาลด</p>
      </div>
      <form role="search" class="flex gap-2" (submit)="$event.preventDefault(); search(text.value)">
        <input
          #text
          type="search"
          class="field-input min-w-0 flex-1"
          maxlength="100"
          aria-label="ค้นหาสินค้าของร้าน"
          i18n-aria-label
          placeholder="ค้นหาชื่อสินค้า"
          i18n-placeholder
        />
        <app-shop-button i18n type="submit" variant="secondary">ค้นหา</app-shop-button>
      </form>

      @if (products.error() ?? stock.error(); as failure) {
        <p class="panel text-danger" role="alert">{{ message(failure) }}</p>
      }
      @if (products.hasValue()) {
        <form class="space-y-4" (submit)="$event.preventDefault(); save()">
          <div class="panel overflow-x-auto">
            <table class="w-full">
              <thead class="text-left text-xs text-ink-muted">
                <tr>
                  <th i18n scope="col" class="pb-2 font-medium">สินค้า</th>
                  <th i18n scope="col" class="pb-2 pl-2 font-medium">ราคา (บาท)</th>
                  <th i18n scope="col" class="pb-2 pl-2 font-medium">คงคลัง (ชิ้น)</th>
                </tr>
              </thead>
              @for (item of products.value().items; track item.id) {
                <tbody class="border-t border-border-subtle" data-testid="product">
                  <tr>
                    <th scope="rowgroup" colspan="3" class="pt-3 text-left font-semibold">
                      <span class="flex items-center gap-2">
                        <app-product-image
                          class="w-8 shrink-0 text-sm"
                          name=""
                          [url]="item.imageUrl"
                          [lazy]="true"
                        />
                        <span class="line-clamp-1">{{ item.name }}</span>
                      </span>
                      @if (problems()[item.id]; as problem) {
                        <p class="mt-1 text-xs font-normal text-danger" role="alert">
                          {{ problem }}
                        </p>
                      }
                    </th>
                  </tr>
                  @for (variant of item.variants; track variant.id) {
                    @let label = labelOf(variant);
                    <tr>
                      <td class="py-1.5">
                        {{ label }}
                        <span class="block font-mono text-xs text-ink-muted">{{
                          variant.sku
                        }}</span>
                      </td>
                      <td class="py-1.5 pl-2 align-top">
                        <input
                          appOnly="decimal"
                          type="number"
                          class="field-input w-28"
                          required
                          min="0.01"
                          max="999999999.99"
                          step="0.01"
                          ariaLabel="ราคา {{ item.name }} {{ label }}"
                          i18n-ariaLabel
                          [class.border-brand-primary]="edits()[variant.id]?.price !== undefined"
                          [value]="edits()[variant.id]?.price ?? variant.price"
                          (change)="
                            edit(variant.id, 'price', $any($event.target).value, variant.price)
                          "
                        />
                      </td>
                      <td class="py-1.5 pl-2 align-top">
                        @if (stockOf().get(variant.id); as units) {
                          <input
                            appOnly="digits"
                            type="number"
                            class="field-input w-24"
                            required
                            max="1000000"
                            step="1"
                            ariaLabel="คงคลัง {{ item.name }} {{ label }}"
                            i18n-ariaLabel
                            [min]="units.reserved"
                            [class.border-brand-primary]="edits()[variant.id]?.onHand !== undefined"
                            [value]="edits()[variant.id]?.onHand ?? units.onHand"
                            (change)="
                              edit(variant.id, 'onHand', $any($event.target).value, units.onHand)
                            "
                          />
                          @if (units.reserved > 0) {
                            <p i18n class="mt-0.5 text-xs text-ink-muted">
                              จองอยู่ {{ units.reserved }}
                            </p>
                          }
                          @if (problems()[variant.id]; as problem) {
                            <p class="mt-0.5 text-xs text-danger" role="alert">{{ problem }}</p>
                          }
                        } @else if (stock.isLoading()) {
                          <span class="skeleton h-9 w-24 rounded-xl"></span>
                        } @else {
                          <span i18n class="text-xs text-ink-muted">ยังไม่พร้อม</span>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              } @empty {
                <tbody>
                  <tr>
                    <td i18n colspan="3" class="py-4 text-center text-ink-muted">ไม่พบสินค้า</td>
                  </tr>
                </tbody>
              }
            </table>
          </div>
          <div class="panel sticky bottom-16 flex flex-wrap items-center gap-3 md:bottom-2">
            <app-shop-button type="submit" [disabled]="saving() || changed() === 0">
              @if (saving()) {
                <ng-container i18n>กำลังบันทึก…</ng-container>
              } @else {
                <ng-container i18n>บันทึก ({{ changed() }})</ng-container>
              }
            </app-shop-button>
            @if (changed() > 0 && !saving()) {
              <button
                i18n
                type="button"
                class="font-medium text-danger hover:underline"
                (click)="discard()"
              >
                ทิ้งการแก้ไข
              </button>
            }
            @if (notice()) {
              <p class="font-medium text-brand-primary" role="status">{{ notice() }}</p>
            }
            @if (error()) {
              <p class="text-danger" role="alert">{{ error() }}</p>
            }
            @if (products.value().totalPages > 1) {
              <div class="ml-auto flex items-center gap-3">
                <app-shop-button
                  i18n
                  variant="secondary"
                  [disabled]="page() === 0"
                  (pressed)="open(page() - 1)"
                >
                  ก่อนหน้า
                </app-shop-button>
                <span>{{ page() + 1 }} / {{ products.value().totalPages }}</span>
                <app-shop-button
                  i18n
                  variant="secondary"
                  [disabled]="page() + 1 >= products.value().totalPages"
                  (pressed)="open(page() + 1)"
                >
                  ถัดไป
                </app-shop-button>
              </div>
            }
          </div>
        </form>
      } @else if (!products.error()) {
        <app-skeleton shape="rows" [count]="6" />
      }
    </section>
  `,
})
export class ProductTablePageComponent {
  private readonly api = inject(SellerApi);

  readonly page = signal(0);
  readonly query = signal('');
  readonly products = httpResource<Page<PricedProduct>>(() => ({
    url: '/api/v1/seller/products/prices',
    params: { q: this.query(), page: this.page() },
  }));
  readonly stock = httpResource<readonly StockItem[]>(() => {
    const productId = this.products.hasValue()
      ? this.products.value().items.map((item) => item.id)
      : [];
    return productId.length > 0
      ? { url: '/api/v1/seller/inventory', params: { productId } }
      : undefined;
  });
  readonly stockOf = computed(
    () =>
      new Map(
        this.stock.hasValue() ? this.stock.value().map((item) => [item.variantId, item]) : [],
      ),
  );

  /** Only what differs from what is saved. */
  readonly edits = signal<Readonly<Record<string, Edit>>>({});
  readonly changed = computed(() =>
    Object.values(this.edits()).reduce((sum, edit) => sum + Object.keys(edit).length, 0),
  );
  /** Why something was not saved: prices by product, stock by variant. */
  readonly problems = signal<Readonly<Record<string, string>>>({});
  readonly saving = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;

  labelOf(variant: SellerVariant): string {
    return variant.optionValues.join(' / ') || $localize`แบบมาตรฐาน`;
  }

  edit(variantId: string, field: keyof Edit, text: string, saved: number): void {
    this.notice.set('');
    this.edits.update((edits) => {
      const { [variantId]: known, ...others } = edits;
      const { [field]: _, ...rest } = known ?? {};
      const value = Number(text);
      // An empty field stays on the screen and is refused by the form
      const edit: Edit = text === '' || value === saved ? rest : { ...rest, [field]: value };
      return Object.keys(edit).length > 0 ? { ...others, [variantId]: edit } : others;
    });
  }

  search(text: string): void {
    if (this.mayLeave()) {
      this.query.set(text.trim());
      this.page.set(0);
    }
  }

  open(page: number): void {
    if (this.mayLeave()) {
      this.page.set(page);
    }
  }

  discard(): void {
    this.edits.set({});
    this.problems.set({});
    this.error.set('');
  }

  /** What was refused stays in the table, with the reason. */
  async save(): Promise<void> {
    const edits = this.edits();
    const prices = this.products.value()!.items.flatMap(({ id, version, variants }) => {
      const changes = variants.flatMap((variant) => {
        const price = edits[variant.id]?.price;
        return price === undefined ? [] : [{ id: variant.id, price }];
      });
      return changes.length > 0 ? [{ productId: id, version, variants: changes }] : [];
    });
    const stock = [...this.stockOf().values()].flatMap(({ variantId, onHand: expectedOnHand }) => {
      const onHand = edits[variantId]?.onHand;
      return onHand === undefined ? [] : [{ variantId, onHand, expectedOnHand }];
    });
    this.saving.set(true);
    this.notice.set('');
    this.error.set('');
    this.problems.set({});
    try {
      if (prices.length > 0) {
        for (const { productId, code } of await this.api.changePrices(prices)) {
          const saved = prices.find((change) => change.productId === productId)!;
          this.settle(
            productId,
            code,
            saved.variants.map((variant) => variant.id),
            'price',
          );
        }
      }
      if (stock.length > 0) {
        for (const { variantId, code } of await this.api.changeStock(stock)) {
          this.settle(variantId, code, [variantId], 'onHand');
        }
      }
      if (this.changed() === 0) {
        this.notice.set($localize`บันทึกแล้ว`);
      } else {
        this.error.set($localize`บางรายการยังไม่ได้บันทึก ดูเหตุผลในตาราง`);
      }
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.saving.set(false);
      this.products.reload();
      this.stock.reload();
    }
  }

  private settle(
    id: string,
    code: string | null,
    variantIds: readonly string[],
    field: keyof Edit,
  ): void {
    if (code) {
      this.problems.update((problems) => ({ ...problems, [id]: codeMessage(code, null) }));
      return;
    }
    for (const variantId of variantIds) {
      this.edit(variantId, field, '', 0);
    }
  }

  private mayLeave(): boolean {
    const leave = this.changed() === 0 || confirm($localize`ยังไม่ได้บันทึกที่แก้ไว้ ทิ้งการแก้ไขใช่หรือไม่?`);
    if (leave) {
      this.discard();
    }
    return leave;
  }
}
