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
import {
  Category,
  ProductRequest,
  SellerProduct,
  SizeChart,
  Spec,
} from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { categoryPath } from '../../shared/category-tree';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { MorePicturesComponent } from './more-pictures.component';
import { PicturePickerComponent } from './picture-picker.component';
import { PreorderFieldsComponent } from './preorder-fields.component';
import { ProductOptionsComponent } from './product-options.component';
import { ProductPictures } from './product-pictures';
import { PublishFieldsComponent, Publishing, publishingOf } from './publish-fields.component';
import { saleDraft, SaleFieldsComponent, saleRequest } from './sale-fields.component';
import { SizeChartFieldsComponent } from './size-chart-fields.component';
import { SpecFieldsComponent } from './spec-fields.component';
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
import { VariantRowsComponent } from './variant-rows.component';
import { VideoPickerComponent } from './video-picker.component';

@Component({
  selector: 'app-product-editor-page',
  imports: [
    MorePicturesComponent,
    OnlyCharactersDirective,
    PicturePickerComponent,
    PreorderFieldsComponent,
    ProductOptionsComponent,
    PublishFieldsComponent,
    RouterLink,
    SaleFieldsComponent,
    ShopButtonComponent,
    SizeChartFieldsComponent,
    SkeletonComponent,
    SpecFieldsComponent,
    VariantRowsComponent,
    VideoPickerComponent,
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
      <app-skeleton class="panel mt-4" shape="form" [count]="5" />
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
                    {{ categoryPath(category, categories.value()) }}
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
              [required]="publishing().from !== 'OPEN'"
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
          [url]="pictures.mainUrl()"
          (chosen)="pictures.choose($event)"
          (cleared)="pictures.clear()"
        >
          <p i18n class="text-xs text-ink-muted">
            JPEG, PNG หรือ WebP ระบบจะตัดเป็นสี่เหลี่ยมจัตุรัสจากกลางภาพ
          </p>
        </app-picture-picker>

        <app-more-pictures
          class="panel"
          [max]="maxMorePictures"
          [urls]="pictures.moreUrls()"
          (added)="pictures.add($event)"
          (removed)="pictures.remove($event)"
        >
          <div>
            <h2 i18n class="font-bold">รูปเพิ่มเติม</h2>
            <p i18n class="text-xs text-ink-muted">
              ไม่บังคับ สูงสุด {{ maxMorePictures }} รูป แสดงต่อจากรูปสินค้าตามลำดับที่เพิ่ม
            </p>
          </div>
        </app-more-pictures>

        <app-video-picker
          class="panel"
          [url]="pictures.videoUrl()"
          (chosen)="pictures.chooseVideo($event)"
          (cleared)="pictures.clearVideo()"
        />

        <app-product-options class="panel" [(groups)]="groupDrafts" />

        <app-spec-fields class="panel" [(specs)]="specs" />
        <app-size-chart-fields class="panel" [(chart)]="sizeChart" [sizes]="sizes()" />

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
                    [url]="pictures.optionUrl(value)"
                    (chosen)="pictures.chooseOption(value, $event)"
                    (cleared)="pictures.clearOption(value)"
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
          <app-preorder-fields [(shipsOn)]="preorderShipsOn" />
          <app-sale-fields [(sale)]="sale" />
          @if (!tooManyVariants()) {
            <app-variant-rows
              [rows]="rows()"
              [onSale]="sale().active"
              (changed)="updateRow($event.row, $event.change)"
            />
          }
        </div>

        <app-publish-fields class="panel" [(publishing)]="publishing" />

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
  private readonly api = inject(SellerApi);
  private readonly router = inject(Router);

  readonly productId = inject(ActivatedRoute).snapshot.paramMap.get('id');
  readonly maxVariants = MAX_VARIANTS;
  readonly message = problemMessage;
  readonly categoryPath = categoryPath;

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
  readonly sale = signal(saleDraft(null));
  readonly preorderShipsOn = signal<string | null>(null);
  readonly specs = signal<readonly Spec[]>([]);
  readonly sizeChart = signal<SizeChart | null>(null);
  readonly publishing = signal<Publishing>({ from: 'NOW', at: '' });
  /** Also set after creating a product, so a failed picture upload does not create it again. */
  private saved: SellerProduct | null = null;
  readonly saving = signal(false);
  readonly error = signal('');
  readonly pictures = new ProductPictures((message) => this.error.set(message));

  private readonly groups = computed(() => parseGroups(this.groupDrafts()));
  readonly sizes = computed(
    () => this.groups().find(({ name }) => /ไซ[ซส]|ขนาด|size/i.test(name))?.values ?? [],
  );
  readonly picturedValues = computed(() => this.groups()[0]?.values ?? []);
  readonly tooManyVariants = computed(() => countCombinations(this.groups()) > MAX_VARIANTS);
  readonly rows = computed(() =>
    this.tooManyVariants() ? [] : buildRows(this.groups(), this.edits()),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => this.pictures.release());
    effect(() => {
      if (this.existing.hasValue()) {
        const product = this.existing.value();
        untracked(() => this.load(product));
      }
    });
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
        salePrice: this.sale().active && salePrice !== '' ? Number(salePrice) : null,
        optionValues,
      })),
      sale: saleRequest(this.sale()),
      weightGrams: this.weightGrams(),
      preorderShipsOn: this.preorderShipsOn(),
      specs: this.specs(),
      sizeChart: this.sizeChart() ?? { measures: [], rows: [] },
    };

    this.saving.set(true);
    this.error.set('');
    try {
      this.saved = this.saved
        ? await this.api.updateProduct(this.saved.id, this.saved.version, request)
        : await this.api.createProduct(request, this.publishing().from !== 'NOW');
      await this.pictures.save(this.api, this.saved.id, this.picturedValues());
      await this.publish(this.saved);
      await this.router.navigateByUrl('/seller');
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.saving.set(false);
    }
  }

  /** After the pictures: nobody should see the product without them. */
  private async publish(saved: SellerProduct): Promise<void> {
    const { from, at } = this.publishing();
    const before = publishingOf(saved);
    if (from !== before.from || (from === 'TIME' && at !== before.at)) {
      const publishAt = from === 'TIME' ? new Date(at).toISOString() : null;
      await this.api.setProductHidden(saved.id, from !== 'NOW', publishAt);
    }
  }

  private load(product: SellerProduct): void {
    this.saved = product;
    this.publishing.set(publishingOf(product));
    this.pictures.load(product);
    this.sale.set(saleDraft(product.sale));
    this.preorderShipsOn.set(product.preorderShipsOn);
    this.specs.set(product.specs);
    this.sizeChart.set(product.sizeChart);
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
