import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { EditedShopFront, Shop } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { BundleProductsComponent } from '../coupons/bundle-products.component';
import { PICTURE_TYPES } from './picture-picker.component';
import { coverPicture } from './square-picture';

type Named = EditedShopFront['products'][number];

interface GroupDraft {
  /** Only for the page: a new group has no `id` yet. */
  readonly key: string;
  readonly id?: string;
  readonly name: string;
  readonly products: readonly Named[];
}

/** What customers see on the page of the shop, besides the list of all products. */
@Component({
  selector: 'app-shop-front-page',
  imports: [BundleProductsComponent, RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="max-w-2xl space-y-4 text-sm">
      <div class="flex flex-wrap items-baseline justify-between gap-2">
        <h1 i18n class="text-xl font-bold text-ink-primary">ตกแต่งหน้าร้าน</h1>
        @if (shop.hasValue()) {
          <a
            i18n
            [routerLink]="['/shops', shop.value().id]"
            class="font-semibold text-brand-primary hover:underline"
          >
            ดูหน้าร้านที่ลูกค้าเห็น →
          </a>
        }
      </div>
      @if (shop.error() ?? front.error(); as failure) {
        <p class="panel text-danger" role="alert">{{ message(failure) }}</p>
      } @else if (shop.hasValue() && front.hasValue()) {
        <section class="panel space-y-3" aria-labelledby="cover-heading">
          <div>
            <h2 i18n id="cover-heading" class="font-bold">รูปปก</h2>
            <p i18n class="text-xs text-ink-muted">
              แสดงบนสุดของหน้าร้าน ระบบตัดเป็นภาพกว้าง 3 ต่อ 1 จากกลางภาพ และบันทึกทันที
            </p>
          </div>
          @if (front.value().coverUrl; as cover) {
            <img
              class="aspect-3/1 w-full rounded-xl bg-surface-canvas object-cover"
              width="1500"
              height="500"
              alt="รูปปกของร้าน"
              i18n-alt
              [src]="cover"
            />
          }
          <div class="flex items-center gap-4">
            <label
              class="inline-block cursor-pointer rounded-xl border border-border-subtle bg-surface-card px-4 py-2 font-medium focus-within:outline-2 focus-within:outline-brand-primary hover:bg-surface-canvas"
            >
              @if (front.value().coverUrl) {
                <ng-container i18n>เปลี่ยนรูปปก</ng-container>
              } @else {
                <ng-container i18n>เลือกรูปปก</ng-container>
              }
              <input
                #file
                class="sr-only"
                type="file"
                [accept]="pictureTypes"
                [disabled]="busy()"
                (change)="saveCover(file.files?.[0]); file.value = ''"
              />
            </label>
            @if (front.value().coverUrl) {
              <button
                i18n
                type="button"
                class="font-medium text-danger hover:underline"
                [disabled]="busy()"
                (click)="removeCover()"
              >
                ลบรูปปก
              </button>
            }
          </div>
        </section>

        <form class="space-y-4" (submit)="$event.preventDefault(); save()">
          <section class="panel space-y-3" aria-labelledby="featured-heading">
            <div>
              <h2 i18n id="featured-heading" class="font-bold">สินค้าแนะนำ</h2>
              <p i18n class="text-xs text-ink-muted">
                แถวแรกของหน้าร้าน ตามลำดับที่เลือก สูงสุด {{ maxFeatured }} รายการ
              </p>
            </div>
            <app-bundle-products
              [shopId]="shop.value().id"
              [max]="maxFeatured"
              [(picked)]="featured"
            />
          </section>

          <section class="panel space-y-3" aria-labelledby="groups-heading">
            <div>
              <h2 i18n id="groups-heading" class="font-bold">กลุ่มสินค้าของร้าน</h2>
              <p i18n class="text-xs text-ink-muted">
                เช่น มาใหม่ หรือ ชุดทำงาน ลูกค้ากดดูทีละกลุ่มได้ กลุ่มที่ไม่มีสินค้าขายอยู่จะไม่แสดง
              </p>
            </div>
            @for (group of groups(); track group.key; let i = $index) {
              <div class="space-y-3 rounded-xl border border-border-subtle p-3" data-testid="group">
                <div class="flex flex-wrap items-end gap-3">
                  <label class="min-w-0 flex-1 basis-32 font-medium">
                    <ng-container i18n>ชื่อกลุ่ม </ng-container>
                    <input
                      class="field-input mt-1"
                      required
                      maxlength="50"
                      [value]="group.name"
                      (input)="change(group.key, { name: $any($event.target).value })"
                    />
                  </label>
                  <button
                    i18n
                    type="button"
                    class="py-2 font-medium text-brand-primary hover:underline disabled:opacity-50"
                    ariaLabel="เลื่อนขึ้น: {{ group.name }}"
                    i18n-ariaLabel
                    [disabled]="i === 0"
                    (click)="moveUp(i)"
                  >
                    เลื่อนขึ้น
                  </button>
                  <button
                    i18n
                    type="button"
                    class="py-2 font-medium text-danger hover:underline"
                    ariaLabel="ลบกลุ่ม {{ group.name }}"
                    i18n-ariaLabel
                    (click)="remove(group.key)"
                  >
                    ลบกลุ่ม
                  </button>
                </div>
                <details
                  [open]="opened().has(group.key)"
                  (toggle)="toggle(group.key, $any($event.target).open)"
                >
                  <summary i18n class="cursor-pointer font-medium text-brand-primary">
                    สินค้าในกลุ่ม ({{ group.products.length }})
                  </summary>
                  @if (opened().has(group.key)) {
                    <app-bundle-products
                      class="mt-3"
                      [shopId]="shop.value().id"
                      [max]="maxInGroup"
                      [picked]="group.products"
                      (pickedChange)="change(group.key, { products: $event })"
                    />
                  }
                </details>
              </div>
            }
            @if (groups().length < maxGroups) {
              <app-shop-button i18n variant="secondary" (pressed)="add()">+ เพิ่มกลุ่ม</app-shop-button>
            }
          </section>

          <app-shop-button i18n type="submit" [disabled]="busy()">บันทึกหน้าร้าน</app-shop-button>
        </form>
      } @else {
        <app-skeleton class="panel" shape="form" [count]="3" />
      }
      @if (notice()) {
        <p class="font-medium text-brand-primary" role="status">{{ notice() }}</p>
      }
      @if (error()) {
        <p class="text-danger" role="alert">{{ error() }}</p>
      }
    </section>
  `,
})
export class ShopFrontPageComponent {
  private readonly api = inject(SellerApi);
  readonly pictureTypes = PICTURE_TYPES;
  /** As in catalog-service, like the next two. */
  readonly maxFeatured = 12;
  readonly maxGroups = 20;
  readonly maxInGroup = 200;

  readonly shop = httpResource<Shop>(() => '/api/v1/seller/shop');
  readonly front = httpResource<EditedShopFront>(() => '/api/v1/seller/shop/front');
  readonly featured = signal<readonly Named[]>([]);
  readonly groups = signal<readonly GroupDraft[]>([]);
  /** Groups whose products are shown: each looks for products of its own. */
  readonly opened = signal<ReadonlySet<string>>(new Set());
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;
  /** A new cover must not undo what is being typed. */
  private readonly arranged = computed(() => (this.front.hasValue() ? this.front.value() : null), {
    equal: (a, b) => a?.groups === b?.groups && a?.products === b?.products,
  });

  constructor() {
    effect(() => {
      const front = this.arranged();
      if (front) {
        untracked(() => this.load(front));
      }
    });
  }

  add(): void {
    const key = crypto.randomUUID();
    this.groups.update((groups) => [...groups, { key, name: '', products: [] }]);
    this.toggle(key, true);
  }

  toggle(key: string, open: boolean): void {
    this.opened.update(
      (keys) => new Set([...keys].filter((one) => one !== key).concat(open ? key : [])),
    );
  }

  change(key: string, change: Partial<GroupDraft>): void {
    this.groups.update((groups) =>
      groups.map((group) => (group.key === key ? { ...group, ...change } : group)),
    );
  }

  remove(key: string): void {
    this.groups.update((groups) => groups.filter((group) => group.key !== key));
  }

  moveUp(index: number): void {
    this.groups.update((groups) => [
      ...groups.slice(0, index - 1),
      groups[index],
      groups[index - 1],
      ...groups.slice(index + 1),
    ]);
  }

  async save(): Promise<void> {
    await this.run($localize`บันทึกหน้าร้านแล้ว`, async () => {
      this.front.set(
        await this.api.arrangeShop({
          featuredProductIds: this.featured().map(({ id }) => id),
          groups: this.groups().map(({ id, name, products }) => ({
            id,
            name: name.trim(),
            productIds: products.map((product) => product.id),
          })),
        }),
      );
    });
  }

  async saveCover(file: File | undefined): Promise<void> {
    if (!file) {
      return;
    }
    let picture: Blob;
    try {
      picture = await coverPicture(file);
    } catch {
      this.error.set($localize`เปิดรูปนี้ไม่ได้ กรุณาใช้ไฟล์ JPEG, PNG หรือ WebP`);
      return;
    }
    await this.run($localize`บันทึกรูปปกแล้ว`, async () => {
      const { imageUrl } = await this.api.replaceShopCover(picture);
      this.showCover(imageUrl);
    });
  }

  async removeCover(): Promise<void> {
    await this.run($localize`ลบรูปปกแล้ว`, async () => {
      await this.api.removeShopCover();
      this.showCover(null);
    });
  }

  private showCover(coverUrl: string | null): void {
    this.front.update((front) => front && { ...front, coverUrl });
  }

  private load(front: EditedShopFront): void {
    const byId = new Map(front.products.map((product) => [product.id, product]));
    const named = (ids: readonly string[]) => ids.flatMap((id) => byId.get(id) ?? []);
    this.featured.set(named(front.featuredProductIds));
    this.groups.set(
      front.groups.map(({ id, name, productIds }) => ({
        key: id,
        id,
        name,
        products: named(productIds),
      })),
    );
  }

  private async run(notice: string, action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await action();
      this.notice.set(notice);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
