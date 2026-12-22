import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Category, ProductRequest, SellerProduct } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { squarePicture } from './square-picture';
import {
  buildRows,
  countCombinations,
  editsFromProduct,
  fillBlanks,
  MAX_VARIANTS,
  OptionGroupDraft,
  parseGroups,
  VariantEdit,
  VariantEdits,
  VariantRow,
} from './variant-matrix';

const MAX_OPTION_GROUPS = 3;
const PICTURE_TYPES = 'image/jpeg,image/png,image/webp';

@Component({
  selector: 'app-product-editor-page',
  imports: [OnlyCharactersDirective, ProductImageComponent, RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a routerLink="/seller" class="text-sm font-medium text-brand-primary hover:underline">
      ← กลับ Seller Center
    </a>
    <h1 class="mt-2 text-xl font-bold text-ink-primary">
      {{ productId ? 'แก้ไขสินค้า' : 'เพิ่มสินค้า' }}
    </h1>

    @if (existing.error()) {
      <p class="panel mt-4 text-sm text-danger" role="alert">{{ message(existing.error()) }}</p>
    } @else if (productId && !existing.hasValue()) {
      <p class="mt-4 text-sm text-ink-muted" role="status">กำลังโหลด…</p>
    } @else {
      <form class="mt-4 space-y-4" (submit)="$event.preventDefault(); save()">
        <div class="panel space-y-4">
          <label class="block text-sm font-medium">
            ชื่อสินค้า
            <input
              class="field-input mt-1"
              name="name"
              required
              maxlength="150"
              placeholder="เช่น แก้วเซรามิกทำมือ"
              [value]="name()"
              (input)="name.set($any($event.target).value)"
            />
          </label>
          <label class="block text-sm font-medium">
            หมวดหมู่
            <select
              class="field-select mt-1"
              name="category"
              required
              (change)="categoryId.set($any($event.target).value)"
            >
              <option value="" hidden [selected]="categoryId() === ''">เลือกหมวดหมู่</option>
              @if (categories.hasValue()) {
                @for (category of categories.value(); track category.id) {
                  <option [value]="category.id" [selected]="category.id === categoryId()">
                    {{ category.name }}
                  </option>
                }
              }
            </select>
          </label>
          <label class="block text-sm font-medium">
            รายละเอียด
            <textarea
              class="field-input mt-1"
              name="description"
              rows="5"
              required
              maxlength="5000"
              placeholder="วัสดุ ขนาด วิธีใช้ และสิ่งที่อยู่ในกล่อง"
              [value]="description()"
              (input)="description.set($any($event.target).value)"
            ></textarea>
          </label>
        </div>

        <div class="panel flex flex-wrap items-center gap-4">
          <app-product-image class="w-32 text-5xl" [name]="name()" [url]="pictureUrl()" />
          <div class="space-y-2 text-sm">
            <p class="font-medium" id="picture-label">รูปสินค้า</p>
            <!-- The button of a file input is in the language of the browser, so it is only there for keyboards -->
            <label
              class="inline-block cursor-pointer rounded-xl border border-border-subtle bg-surface-card px-4 py-2 font-medium focus-within:outline-2 focus-within:outline-brand-primary hover:bg-surface-canvas"
            >
              {{ pictureUrl() ? 'เปลี่ยนรูป' : 'เลือกรูป' }}
              <input
                class="sr-only"
                type="file"
                aria-describedby="picture-label"
                name="picture"
                [accept]="pictureTypes"
                (change)="
                  choosePicture($any($event.target).files[0]); $any($event.target).value = ''
                "
              />
            </label>
            <p class="text-xs text-ink-muted">JPEG, PNG หรือ WebP ระบบจะตัดเป็นสี่เหลี่ยมจัตุรัสจากกลางภาพ</p>
            @if (pictureUrl()) {
              <button
                type="button"
                class="font-medium text-danger hover:underline"
                (click)="clearPicture()"
              >
                ลบรูป
              </button>
            }
          </div>
        </div>

        <div class="panel space-y-3">
          <div class="flex items-center justify-between gap-3">
            <div>
              <h2 class="font-bold">ตัวเลือกสินค้า</h2>
              <p class="text-xs text-ink-muted">เช่น สี: ดำ, ขาว — ไม่ต้องเพิ่มถ้าสินค้ามีแบบเดียว</p>
            </div>
            <app-shop-button
              variant="secondary"
              [disabled]="groupDrafts().length >= maxGroups"
              (pressed)="addGroup()"
            >
              + เพิ่มตัวเลือก
            </app-shop-button>
          </div>
          @for (group of groupDrafts(); track $index) {
            <div class="grid items-end gap-2 sm:grid-cols-[1fr_2fr_auto]">
              <label class="text-sm font-medium">
                ชื่อตัวเลือก
                <input
                  class="field-input mt-1"
                  required
                  maxlength="50"
                  placeholder="สี"
                  [value]="group.name"
                  (input)="updateGroup($index, { name: $any($event.target).value })"
                />
              </label>
              <label class="text-sm font-medium">
                ค่า (คั่นด้วยจุลภาค)
                <input
                  class="field-input mt-1"
                  required
                  placeholder="ดำ, ขาว"
                  [value]="group.valuesText"
                  (input)="updateGroup($index, { valuesText: $any($event.target).value })"
                />
              </label>
              <button
                type="button"
                class="py-2 text-sm font-medium text-danger hover:underline"
                (click)="removeGroup($index)"
              >
                ลบ
              </button>
            </div>
          }
        </div>

        <div class="panel space-y-3">
          <div class="flex items-center justify-between gap-3">
            <h2 class="font-bold">ราคาและ SKU</h2>
            @if (rows().length > 1) {
              <app-shop-button variant="secondary" (pressed)="fillBlankRows()">
                เติมช่องว่างอัตโนมัติ
              </app-shop-button>
            }
          </div>
          @if (tooManyVariants()) {
            <p class="text-sm text-danger" role="alert">
              มีได้ไม่เกิน {{ maxVariants }} แบบต่อสินค้า กรุณาลดจำนวนค่า
            </p>
          }
          @for (row of rows(); track row.key) {
            <div
              data-testid="variant-row"
              class="grid grid-cols-2 items-center gap-2 border-t border-border-subtle pt-3 first-of-type:border-0 sm:grid-cols-[1.5fr_2fr_1fr]"
            >
              <label class="col-span-2 flex items-center gap-2 text-sm font-medium sm:col-span-1">
                @if (row.optionValues.length > 0) {
                  <input
                    type="checkbox"
                    class="accent-brand-primary"
                    [checked]="row.enabled"
                    (change)="updateRow(row, { enabled: $any($event.target).checked })"
                  />
                  {{ row.optionValues.join(' / ') }}
                } @else {
                  แบบมาตรฐาน
                }
              </label>
              <input
                appOnly="sku"
                class="field-input"
                placeholder="SKU เช่น MUG-RED"
                maxlength="64"
                [attr.aria-label]="'SKU ' + row.optionValues.join(' / ')"
                [required]="row.enabled"
                [disabled]="!row.enabled"
                [value]="row.sku"
                (input)="updateRow(row, { sku: $any($event.target).value })"
              />
              <input
                appOnly="decimal"
                class="field-input"
                type="number"
                min="0.01"
                max="999999999.99"
                step="0.01"
                placeholder="ราคา (บาท)"
                [attr.aria-label]="'ราคา ' + row.optionValues.join(' / ')"
                [required]="row.enabled"
                [disabled]="!row.enabled"
                [value]="row.price"
                (input)="updateRow(row, { price: $any($event.target).value })"
              />
            </div>
          }
        </div>

        @if (error()) {
          <p class="text-sm text-danger" role="alert">{{ error() }}</p>
        }
        <app-shop-button type="submit" [disabled]="saving() || tooManyVariants()">
          {{ saving() ? 'กำลังบันทึก…' : 'บันทึกสินค้า' }}
        </app-shop-button>
      </form>
    }
  `,
})
export class ProductEditorPageComponent {
  private readonly api = inject(ShopApi);
  private readonly router = inject(Router);

  readonly productId = inject(ActivatedRoute).snapshot.paramMap.get('id');
  readonly maxGroups = MAX_OPTION_GROUPS;
  readonly maxVariants = MAX_VARIANTS;
  readonly message = problemMessage;

  readonly categories = httpResource<readonly Category[]>(() => '/api/v1/categories');
  readonly existing = httpResource<SellerProduct>(() =>
    this.productId ? `/api/v1/seller/products/${this.productId}` : undefined,
  );

  readonly name = signal('');
  readonly description = signal('');
  readonly categoryId = signal('');
  readonly groupDrafts = signal<readonly OptionGroupDraft[]>([]);
  private readonly edits = signal<VariantEdits>({});
  readonly pictureTypes = PICTURE_TYPES;
  /** Chosen but not uploaded yet. */
  readonly newPicture = signal<{ readonly file: Blob; readonly url: string } | null>(null);
  private readonly savedPictureUrl = signal<string | null>(null);
  readonly pictureUrl = computed(() => this.newPicture()?.url ?? this.savedPictureUrl());
  private pictureRemoved = false;
  /** Also set after creating a product, so a failed picture upload does not create it again. */
  private saved: { readonly id: string; readonly version: number } | null = null;
  readonly saving = signal(false);
  readonly error = signal('');

  private readonly groups = computed(() => parseGroups(this.groupDrafts()));
  readonly tooManyVariants = computed(() => countCombinations(this.groups()) > MAX_VARIANTS);
  readonly rows = computed(() =>
    this.tooManyVariants() ? [] : buildRows(this.groups(), this.edits()),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => this.releasePreview());
    effect(() => {
      if (this.existing.hasValue()) {
        const product = this.existing.value();
        untracked(() => this.load(product));
      }
    });
  }

  addGroup(): void {
    this.groupDrafts.update((groups) => [...groups, { name: '', valuesText: '' }]);
  }

  updateGroup(index: number, change: Partial<OptionGroupDraft>): void {
    this.groupDrafts.update((groups) =>
      groups.map((group, i) => (i === index ? { ...group, ...change } : group)),
    );
  }

  removeGroup(index: number): void {
    this.groupDrafts.update((groups) => groups.filter((_, i) => i !== index));
  }

  updateRow(row: VariantRow, change: Partial<VariantEdit>): void {
    const { sku, price, enabled } = row;
    // The row may be older than the latest edit, when two fields change before the page is drawn again
    this.edits.update((edits) => ({
      ...edits,
      [row.key]: { ...(edits[row.key] ?? { sku, price, enabled }), ...change },
    }));
  }

  fillBlankRows(): void {
    const prefix = `SKU${Date.now().toString(36).toUpperCase()}`;
    this.edits.update((edits) => ({ ...edits, ...fillBlanks(this.rows(), prefix) }));
  }

  async choosePicture(file: File | undefined): Promise<void> {
    if (!file) {
      return;
    }
    this.error.set('');
    try {
      // Decoding decides, not file.type: browsers leave it empty for types that the system does not know
      const picture = await squarePicture(file);
      this.releasePreview();
      this.newPicture.set({ file: picture, url: URL.createObjectURL(picture) });
    } catch {
      this.error.set('เปิดรูปนี้ไม่ได้ กรุณาใช้ไฟล์ JPEG, PNG หรือ WebP');
    }
  }

  clearPicture(): void {
    this.releasePreview();
    this.newPicture.set(null);
    this.pictureRemoved = this.savedPictureUrl() !== null;
    this.savedPictureUrl.set(null);
  }

  async save(): Promise<void> {
    const variants = this.rows().filter((row) => row.enabled);
    if (variants.length === 0) {
      this.error.set('ต้องเปิดขายอย่างน้อย 1 แบบ และทุกตัวเลือกต้องมีค่า');
      return;
    }
    const request: ProductRequest = {
      name: this.name(),
      description: this.description(),
      categoryId: this.categoryId(),
      optionGroups: this.groups(),
      variants: variants.map(({ sku, price, optionValues }) => ({
        sku,
        price: Number(price),
        optionValues,
      })),
    };

    this.saving.set(true);
    this.error.set('');
    try {
      this.saved = this.saved
        ? await this.api.updateProduct(this.saved.id, this.saved.version, request)
        : await this.api.createProduct(request);
      const picture = this.newPicture();
      if (picture) {
        await this.api.setProductPicture(this.saved.id, picture.file);
      } else if (this.pictureRemoved) {
        await this.api.removeProductPicture(this.saved.id);
      }
      await this.router.navigateByUrl('/seller');
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.saving.set(false);
    }
  }

  private releasePreview(): void {
    const picture = this.newPicture();
    if (picture) {
      URL.revokeObjectURL(picture.url);
    }
  }

  private load(product: SellerProduct): void {
    this.saved = product;
    this.savedPictureUrl.set(product.imageUrl);
    this.name.set(product.name);
    this.description.set(product.description);
    this.categoryId.set(product.categoryId);
    this.groupDrafts.set(
      product.optionGroups.map((group) => ({
        name: group.name,
        valuesText: group.values.join(', '),
      })),
    );
    this.edits.set(editsFromProduct(product.optionGroups, product.variants));
  }
}
