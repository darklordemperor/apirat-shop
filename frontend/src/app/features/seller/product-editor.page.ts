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
import { toDateTimeInput } from '../../shared/format-date-time';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { MorePicturesComponent } from './more-pictures.component';
import { PicturePickerComponent } from './picture-picker.component';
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

/** Chosen but not uploaded yet. */
interface NewPicture {
  readonly file: Blob;
  readonly url: string;
}

/** One of the pictures after the main one; without a file it is saved already. */
interface MorePicture {
  readonly file?: Blob;
  readonly url: string;
}

@Component({
  selector: 'app-product-editor-page',
  imports: [
    MorePicturesComponent,
    OnlyCharactersDirective,
    PicturePickerComponent,
    RouterLink,
    ShopButtonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <a i18n routerLink="/seller" class="text-sm font-medium text-brand-primary hover:underline">
      ← กลับ Seller Center
    </a>
    <h1 class="mt-2 text-xl font-bold text-ink-primary">
      @if (productId) {
        <ng-container i18n>แก้ไขสินค้า</ng-container>
      } @else {
        <ng-container i18n>เพิ่มสินค้า</ng-container>
      }
    </h1>

    @if (existing.error()) {
      <p class="panel mt-4 text-sm text-danger" role="alert">{{ message(existing.error()) }}</p>
    } @else if (productId && !existing.hasValue()) {
      <p i18n class="mt-4 text-sm text-ink-muted" role="status">กำลังโหลด…</p>
    } @else {
      <form class="mt-4 space-y-4" (submit)="$event.preventDefault(); save()">
        <div class="panel space-y-4">
          <label class="block text-sm font-medium">
            <ng-container i18n>ชื่อสินค้า </ng-container>
            <input
              class="field-input mt-1"
              name="name"
              required
              maxlength="150"
              placeholder="เช่น แก้วเซรามิกทำมือ"
              i18n-placeholder
              [value]="name()"
              (input)="name.set($any($event.target).value)"
            />
          </label>
          <label class="block text-sm font-medium">
            <ng-container i18n>หมวดหมู่ </ng-container>
            <select
              class="field-select mt-1"
              name="category"
              required
              (change)="categoryId.set($any($event.target).value)"
            >
              <option i18n value="" hidden [selected]="categoryId() === ''">เลือกหมวดหมู่</option>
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
            <ng-container i18n>รายละเอียด </ng-container>
            <textarea
              class="field-input mt-1"
              name="description"
              rows="5"
              required
              maxlength="5000"
              placeholder="วัสดุ ขนาด วิธีใช้ และสิ่งที่อยู่ในกล่อง"
              i18n-placeholder
              [value]="description()"
              (input)="description.set($any($event.target).value)"
            ></textarea>
          </label>
          <label class="block text-sm font-medium">
            <ng-container i18n>น้ำหนักต่อชิ้นรวมกล่อง (กรัม) </ng-container>
            <input
              appOnly="digits"
              class="field-input mt-1 w-40"
              type="number"
              name="weight"
              required
              min="1"
              max="100000"
              [value]="weightGrams()"
              (input)="weightGrams.set($any($event.target).valueAsNumber)"
            />
            <span i18n class="mt-1 block text-xs font-normal text-ink-muted">ใช้คิดค่าจัดส่ง</span>
          </label>
        </div>

        <app-picture-picker
          class="panel"
          label="รูปสินค้า"
          i18n-label
          [name]="name()"
          [url]="pictureUrl()"
          (chosen)="choosePicture($event)"
          (cleared)="clearPicture()"
        >
          <p i18n class="text-xs text-ink-muted">
            JPEG, PNG หรือ WebP ระบบจะตัดเป็นสี่เหลี่ยมจัตุรัสจากกลางภาพ
          </p>
        </app-picture-picker>

        <app-more-pictures
          class="panel"
          [max]="maxMorePictures"
          [urls]="moreUrls()"
          (added)="addPictures($event)"
          (removed)="removePicture($event)"
        >
          <div>
            <h2 i18n class="font-bold">รูปเพิ่มเติม</h2>
            <p i18n class="text-xs text-ink-muted">
              ไม่บังคับ สูงสุด {{ maxMorePictures }} รูป แสดงต่อจากรูปสินค้าตามลำดับที่เพิ่ม
            </p>
          </div>
        </app-more-pictures>

        <div class="panel space-y-3">
          <div class="flex items-center justify-between gap-3">
            <div>
              <h2 i18n class="font-bold">ตัวเลือกสินค้า</h2>
              <p i18n class="text-xs text-ink-muted">เช่น สี: ดำ, ขาว — ไม่ต้องเพิ่มถ้าสินค้ามีแบบเดียว</p>
            </div>
            <app-shop-button
              i18n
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
                <ng-container i18n>ชื่อตัวเลือก </ng-container>
                <input
                  class="field-input mt-1"
                  required
                  maxlength="50"
                  placeholder="สี"
                  i18n-placeholder
                  [value]="group.name"
                  (input)="updateGroup($index, { name: $any($event.target).value })"
                />
              </label>
              <label class="text-sm font-medium">
                <ng-container i18n>ค่า (คั่นด้วยจุลภาค) </ng-container>
                <input
                  class="field-input mt-1"
                  required
                  placeholder="ดำ, ขาว"
                  i18n-placeholder
                  [value]="group.valuesText"
                  (input)="updateGroup($index, { valuesText: $any($event.target).value })"
                />
              </label>
              <button
                i18n
                type="button"
                class="py-2 text-sm font-medium text-danger hover:underline"
                (click)="removeGroup($index)"
              >
                ลบ
              </button>
            </div>
          }
        </div>

        @if (picturedValues().length > 0) {
          <div class="panel space-y-3">
            <div>
              <h2 i18n class="font-bold">รูปของแต่ละ{{ groupDrafts()[0].name || optionName }}</h2>
              <p i18n class="text-xs text-ink-muted">ไม่บังคับ แบบที่ไม่มีรูปจะใช้รูปสินค้า</p>
            </div>
            <ul class="grid gap-3 sm:grid-cols-2">
              @for (value of picturedValues(); track value) {
                <li>
                  <app-picture-picker
                    [small]="true"
                    label="รูป {{ value }}"
                    i18n-label
                    [name]="value"
                    [url]="optionPictureUrl(value)"
                    (chosen)="chooseOptionPicture(value, $event)"
                    (cleared)="clearOptionPicture(value)"
                  />
                </li>
              }
            </ul>
          </div>
        }

        <div class="panel space-y-3">
          <div class="flex items-center justify-between gap-3">
            <h2 i18n class="font-bold">ราคาและ SKU</h2>
            @if (rows().length > 1) {
              <app-shop-button i18n variant="secondary" (pressed)="fillBlankRows()">
                เติมช่องว่างอัตโนมัติ
              </app-shop-button>
            }
          </div>
          @if (tooManyVariants()) {
            <p i18n class="text-sm text-danger" role="alert">
              มีได้ไม่เกิน {{ maxVariants }} แบบต่อสินค้า กรุณาลดจำนวนค่า
            </p>
          }
          <label class="flex items-center gap-2 text-sm font-medium">
            <input
              type="checkbox"
              class="accent-brand-primary"
              [checked]="onSale()"
              (change)="onSale.set($any($event.target).checked)"
            />
            <ng-container i18n>ลดราคาตามช่วงเวลา</ng-container>
          </label>
          @if (onSale()) {
            <div class="grid gap-2 sm:grid-cols-2">
              <label class="text-sm font-medium">
                <ng-container i18n>เริ่มลดราคา </ng-container>
                <input
                  class="field-input mt-1"
                  type="datetime-local"
                  required
                  [value]="saleStartsAt()"
                  (input)="saleStartsAt.set($any($event.target).value)"
                />
              </label>
              <label class="text-sm font-medium">
                <ng-container i18n>สิ้นสุด </ng-container>
                <input
                  class="field-input mt-1"
                  type="datetime-local"
                  required
                  [min]="saleStartsAt()"
                  [value]="saleEndsAt()"
                  (input)="saleEndsAt.set($any($event.target).value)"
                />
              </label>
              <label class="text-sm font-medium">
                <ng-container i18n>ขายราคานี้ทั้งหมดกี่ชิ้น </ng-container>
                <input
                  appOnly="digits"
                  class="field-input mt-1"
                  type="number"
                  min="1"
                  max="1000000"
                  placeholder="ไม่จำกัด"
                  i18n-placeholder
                  [value]="saleQuantity()"
                  (input)="saleQuantity.set($any($event.target).value)"
                />
              </label>
              <label class="text-sm font-medium">
                <ng-container i18n>ซื้อได้คนละไม่เกินกี่ชิ้น </ng-container>
                <input
                  appOnly="digits"
                  class="field-input mt-1"
                  type="number"
                  min="1"
                  max="99"
                  placeholder="ไม่จำกัด"
                  i18n-placeholder
                  [value]="salePerCustomer()"
                  (input)="salePerCustomer.set($any($event.target).value)"
                />
              </label>
            </div>
            <p class="text-xs text-ink-muted">
              <ng-container i18n
                >ถ้าจำกัดจำนวน สินค้าจะขึ้นแถว Flash Sale ในหน้าแรก และกลับเป็นราคาปกติทันทีที่ขายครบ
              </ng-container>
              @if (saleClaimed() > 0) {
                <ng-container i18n>ตอนนี้มีคนสั่งแล้ว {{ saleClaimed() }} ชิ้น</ng-container>
              }
            </p>
            <p i18n class="text-xs text-ink-muted">
              ใส่ราคาลดเฉพาะแบบที่ต้องการลด หน้าร้านจะกลับเป็นราคาปกติเองเมื่อสิ้นสุด
            </p>
          }
          @for (row of rows(); track row.key) {
            <div
              data-testid="variant-row"
              class="grid grid-cols-2 items-center gap-2 border-t border-border-subtle pt-3 first-of-type:border-0"
              [class]="
                onSale() ? 'sm:grid-cols-[1.5fr_2fr_1fr_1fr]' : 'sm:grid-cols-[1.5fr_2fr_1fr]'
              "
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
                  <ng-container i18n>แบบมาตรฐาน</ng-container>
                }
              </label>
              <input
                appOnly="sku"
                class="field-input"
                placeholder="SKU เช่น MUG-RED"
                i18n-placeholder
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
                i18n-placeholder
                ariaLabel="ราคา {{ row.optionValues.join(' / ') }}"
                i18n-ariaLabel
                [required]="row.enabled"
                [disabled]="!row.enabled"
                [value]="row.price"
                (input)="updateRow(row, { price: $any($event.target).value })"
              />
              @if (onSale()) {
                <input
                  appOnly="decimal"
                  class="field-input col-start-2 sm:col-start-auto"
                  type="number"
                  min="0.01"
                  max="999999999.99"
                  step="0.01"
                  placeholder="ราคาลด (บาท)"
                  i18n-placeholder
                  ariaLabel="ราคาลด {{ row.optionValues.join(' / ') }}"
                  i18n-ariaLabel
                  [disabled]="!row.enabled"
                  [value]="row.salePrice"
                  (input)="updateRow(row, { salePrice: $any($event.target).value })"
                />
              }
            </div>
          }
        </div>

        @if (error()) {
          <p class="text-sm text-danger" role="alert">{{ error() }}</p>
        }
        <app-shop-button type="submit" [disabled]="saving() || tooManyVariants()">
          @if (saving()) {
            <ng-container i18n>กำลังบันทึก…</ng-container>
          } @else {
            <ng-container i18n>บันทึกสินค้า</ng-container>
          }
        </app-shop-button>
      </form>
    }
  `,
})
export class ProductEditorPageComponent {
  /** As in catalog-service. */
  readonly maxMorePictures = 8;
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
  readonly weightGrams = signal(500);
  readonly categoryId = signal('');
  readonly optionName = $localize`ตัวเลือก`;
  readonly groupDrafts = signal<readonly OptionGroupDraft[]>([]);
  private readonly edits = signal<VariantEdits>({});
  /** Chosen but not uploaded yet. */
  readonly newPicture = signal<NewPicture | null>(null);
  private readonly savedPictureUrl = signal<string | null>(null);
  readonly pictureUrl = computed(() => this.newPicture()?.url ?? this.savedPictureUrl());
  private pictureRemoved = false;
  /** Not saved yet, by option value. Null for a picture to take away. */
  private readonly optionPictureEdits = signal<Readonly<Record<string, NewPicture | null>>>({});
  private readonly savedOptionPictures = signal<Readonly<Record<string, string>>>({});
  private readonly morePictures = signal<readonly MorePicture[]>([]);
  readonly moreUrls = computed(() => this.morePictures().map((picture) => picture.url));
  /** Saved ones to delete. */
  private removedPictures: readonly string[] = [];
  readonly onSale = signal(false);
  readonly saleStartsAt = signal('');
  readonly saleEndsAt = signal('');
  /** Empty for no limit, as is the next one. */
  readonly saleQuantity = signal('');
  readonly salePerCustomer = signal('');
  readonly saleClaimed = signal(0);
  /** Also set after creating a product, so a failed picture upload does not create it again. */
  private saved: { readonly id: string; readonly version: number } | null = null;
  readonly saving = signal(false);
  readonly error = signal('');

  private readonly groups = computed(() => parseGroups(this.groupDrafts()));
  readonly picturedValues = computed(() => this.groups()[0]?.values ?? []);
  readonly tooManyVariants = computed(() => countCombinations(this.groups()) > MAX_VARIANTS);
  readonly rows = computed(() =>
    this.tooManyVariants() ? [] : buildRows(this.groups(), this.edits()),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.releasePreview();
      this.morePictures().forEach(release);
      Object.values(this.optionPictureEdits()).forEach(release);
    });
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
    const { sku, price, salePrice, enabled } = row;
    // The row may be older than the latest edit, when two fields change before the page is drawn again
    this.edits.update((edits) => ({
      ...edits,
      [row.key]: { ...(edits[row.key] ?? { sku, price, salePrice, enabled }), ...change },
    }));
  }

  fillBlankRows(): void {
    const prefix = `SKU${Date.now().toString(36).toUpperCase()}`;
    this.edits.update((edits) => ({ ...edits, ...fillBlanks(this.rows(), prefix) }));
  }

  async choosePicture(file: File | undefined): Promise<void> {
    const picture = await this.open(file);
    if (picture) {
      this.releasePreview();
      this.newPicture.set(picture);
    }
  }

  async addPictures(files: readonly File[]): Promise<void> {
    for (const file of files) {
      const picture = await this.open(file);
      if (!picture) {
        return;
      }
      this.morePictures.update((pictures) => [...pictures, picture]);
    }
  }

  removePicture(index: number): void {
    const picture = this.morePictures()[index];
    if (!picture.file) {
      this.removedPictures = [...this.removedPictures, picture.url];
    }
    release(picture);
    this.morePictures.update((pictures) => pictures.filter((_, i) => i !== index));
  }

  async chooseOptionPicture(value: string, file: File | undefined): Promise<void> {
    const picture = await this.open(file);
    if (picture) {
      this.editOptionPicture(value, picture);
    }
  }

  clearOptionPicture(value: string): void {
    this.editOptionPicture(value, null);
  }

  optionPictureUrl(value: string): string | null {
    const edit = this.optionPictureEdits()[value];
    return edit === undefined ? (this.savedOptionPictures()[value] ?? null) : (edit?.url ?? null);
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
      this.error.set($localize`ต้องเปิดขายอย่างน้อย 1 แบบ และทุกตัวเลือกต้องมีค่า`);
      return;
    }
    const request: ProductRequest = {
      name: this.name(),
      description: this.description(),
      categoryId: this.categoryId(),
      optionGroups: this.groups(),
      variants: variants.map(({ sku, price, salePrice, optionValues }) => ({
        sku,
        price: Number(price),
        salePrice: this.onSale() && salePrice !== '' ? Number(salePrice) : null,
        optionValues,
      })),
      sale: this.onSale()
        ? {
            startsAt: new Date(this.saleStartsAt()).toISOString(),
            endsAt: new Date(this.saleEndsAt()).toISOString(),
            quantity: Number(this.saleQuantity()) || null,
            perCustomer: Number(this.salePerCustomer()) || null,
          }
        : null,
      weightGrams: this.weightGrams(),
    };

    this.saving.set(true);
    this.error.set('');
    try {
      this.saved = this.saved
        ? await this.api.updateProduct(this.saved.id, this.saved.version, request)
        : await this.api.createProduct(request);
      const picture = this.newPicture();
      if (picture || this.pictureRemoved) {
        await this.api.setProductPicture(this.saved.id, picture?.file ?? null);
      }
      await this.saveMorePictures(this.saved.id);
      for (const [value, edit] of Object.entries(this.optionPictureEdits())) {
        // The picture of a value that is gone is gone too
        if (this.picturedValues().includes(value) && (edit || this.savedOptionPictures()[value])) {
          await this.api.setOptionPicture(this.saved.id, value, edit?.file ?? null);
        }
      }
      await this.router.navigateByUrl('/seller');
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.saving.set(false);
    }
  }

  /** Remembers every finished step, so saving again after an error goes on where it stopped. */
  private async saveMorePictures(productId: string): Promise<void> {
    for (const url of this.removedPictures) {
      await this.api.removeProductPicture(productId, url);
      this.removedPictures = this.removedPictures.filter((other) => other !== url);
    }
    for (const picture of this.morePictures()) {
      if (picture.file) {
        const { imageUrl } = await this.api.addProductPicture(productId, picture.file);
        release(picture);
        this.morePictures.update((pictures) =>
          pictures.map((other) => (other === picture ? { url: imageUrl } : other)),
        );
      }
    }
  }

  /** Undefined without a file, and when it is not a picture. */
  private async open(file: File | undefined): Promise<NewPicture | undefined> {
    if (!file) {
      return undefined;
    }
    this.error.set('');
    try {
      // Decoding decides, not file.type: browsers leave it empty for types that the system does not know
      const picture = await squarePicture(file);
      return { file: picture, url: URL.createObjectURL(picture) };
    } catch {
      this.error.set($localize`เปิดรูปนี้ไม่ได้ กรุณาใช้ไฟล์ JPEG, PNG หรือ WebP`);
      return undefined;
    }
  }

  private editOptionPicture(value: string, picture: NewPicture | null): void {
    release(this.optionPictureEdits()[value]);
    this.optionPictureEdits.update((edits) => ({ ...edits, [value]: picture }));
  }

  private releasePreview(): void {
    release(this.newPicture());
  }

  private load(product: SellerProduct): void {
    this.saved = product;
    this.savedPictureUrl.set(product.imageUrl);
    this.savedOptionPictures.set(product.optionImageUrls);
    this.morePictures.set(product.moreImageUrls.map((url) => ({ url })));
    this.onSale.set(product.sale !== null);
    this.saleStartsAt.set(product.sale ? toDateTimeInput(product.sale.startsAt) : '');
    this.saleQuantity.set(String(product.sale?.quantity ?? ''));
    this.salePerCustomer.set(String(product.sale?.perCustomer ?? ''));
    this.saleClaimed.set(product.sale?.claimed ?? 0);
    this.saleEndsAt.set(product.sale ? toDateTimeInput(product.sale.endsAt) : '');
    this.name.set(product.name);
    this.description.set(product.description);
    this.weightGrams.set(product.weightGrams);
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

/** Only chosen files have an address that takes memory. */
function release(picture: MorePicture | null | undefined): void {
  if (picture?.file) {
    URL.revokeObjectURL(picture.url);
  }
}
