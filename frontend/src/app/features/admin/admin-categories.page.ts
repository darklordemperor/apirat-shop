import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ManagedCategory } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { categoryPath } from '../../shared/category-tree';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { ReasonFormComponent } from './reason-form.component';

type Action = 'rename' | 'move' | 'delete';

@Component({
  selector: 'app-admin-categories-page',
  imports: [ReasonFormComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-3">
      <form
        #form
        class="panel flex flex-wrap items-end gap-2"
        (submit)="$event.preventDefault(); create(name.value, slug.value, parent.value, form)"
      >
        <label class="min-w-0 flex-1 basis-48 text-xs font-medium">
          <ng-container i18n>ชื่อหมวดหมู่ใหม่ </ng-container>
          <input
            #name
            class="field-input mt-1"
            required
            maxlength="60"
            placeholder="เช่น สัตว์เลี้ยง"
            i18n-placeholder
          />
        </label>
        <label class="min-w-0 flex-1 basis-48 text-xs font-medium">
          <ng-container i18n>ชื่อในลิงก์ (เปลี่ยนภายหลังไม่ได้) </ng-container>
          <input
            #slug
            class="field-input mt-1 font-mono"
            required
            maxlength="80"
            pattern="[a-z0-9]+(-[a-z0-9]+)*"
            title="ตัวพิมพ์เล็ก a-z และตัวเลข คั่นด้วย -"
            i18n-title
            autocapitalize="none"
            placeholder="เช่น pets"
            i18n-placeholder
          />
        </label>
        <label class="min-w-0 flex-1 basis-48 text-xs font-medium">
          <ng-container i18n>อยู่ใต้หมวด </ng-container>
          <select #parent class="field-select mt-1">
            <option i18n value="">ไม่มี (เป็นหมวดหลัก)</option>
            @for (other of main(); track other.id) {
              <option [value]="other.id">{{ other.name }}</option>
            }
          </select>
        </label>
        <app-shop-button i18n type="submit" [disabled]="busy()">เพิ่มหมวดหมู่</app-shop-button>
      </form>
      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }
      @if (categories.error()) {
        <p class="panel text-sm text-danger" role="alert">{{ message(categories.error()) }}</p>
      } @else if (categories.hasValue()) {
        <ol class="space-y-2">
          @for (category of categories.value(); track category.id) {
            @let siblings = siblingsOf(category);
            <li
              class="panel space-y-3 text-sm"
              data-testid="category"
              [class.ml-8]="category.parentId"
            >
              <div class="flex flex-wrap items-center gap-x-4 gap-y-2">
                <div class="min-w-0 flex-1 basis-40">
                  <p class="font-semibold">{{ category.name }}</p>
                  <p i18n class="text-xs text-ink-muted">
                    <span class="font-mono">{{ category.slug }}</span> · สินค้า
                    {{ category.products }} รายการ
                  </p>
                </div>
                <div class="flex flex-wrap items-center gap-3 font-medium text-brand-primary">
                  <button
                    type="button"
                    class="size-8 disabled:opacity-40"
                    [disabled]="busy() || siblings[0] === category"
                    ariaLabel="เลื่อน {{ category.name }} ขึ้น"
                    i18n-ariaLabel
                    (click)="swap(category, -1)"
                  >
                    ↑
                  </button>
                  <button
                    type="button"
                    class="size-8 disabled:opacity-40"
                    [disabled]="busy() || siblings.at(-1) === category"
                    ariaLabel="เลื่อน {{ category.name }} ลง"
                    i18n-ariaLabel
                    (click)="swap(category, 1)"
                  >
                    ↓
                  </button>
                  <button
                    i18n
                    type="button"
                    class="hover:underline"
                    (click)="open('rename', category)"
                  >
                    เปลี่ยนชื่อ
                  </button>
                  @if (!hasOthersBelow(category)) {
                    <button
                      i18n
                      type="button"
                      class="hover:underline"
                      (click)="open('move', category)"
                    >
                      ย้าย
                    </button>
                  }
                  @if (categories.value().length > 1 && !hasOthersBelow(category)) {
                    <button
                      i18n
                      type="button"
                      class="text-danger hover:underline"
                      (click)="open('delete', category)"
                    >
                      ลบ
                    </button>
                  }
                </div>
              </div>
              @if (editing().id === category.id) {
                @if (editing().action === 'rename') {
                  <form
                    class="flex flex-wrap gap-2"
                    (submit)="$event.preventDefault(); rename(category, newName.value)"
                  >
                    <input
                      #newName
                      class="field-input min-w-0 flex-1 basis-48"
                      required
                      maxlength="60"
                      aria-label="ชื่อใหม่"
                      i18n-aria-label
                      [value]="category.name"
                    />
                    <app-shop-button i18n type="submit" [disabled]="busy()">บันทึก</app-shop-button>
                    <app-shop-button i18n variant="secondary" (pressed)="close()"
                      >ยกเลิก</app-shop-button
                    >
                  </form>
                } @else if (editing().action === 'move') {
                  <form
                    class="flex flex-wrap items-end gap-2"
                    (submit)="$event.preventDefault(); move(category, newParent.value)"
                  >
                    <label class="min-w-0 flex-1 basis-48 text-xs font-medium">
                      <ng-container i18n>ย้ายไปอยู่ใต้หมวด </ng-container>
                      <select #newParent class="field-select mt-1">
                        <option i18n value="">ไม่มี (เป็นหมวดหลัก)</option>
                        @for (other of main(); track other.id) {
                          @if (other.id !== category.id) {
                            <option [value]="other.id" [selected]="other.id === category.parentId">
                              {{ other.name }}
                            </option>
                          }
                        }
                      </select>
                    </label>
                    <app-shop-button i18n type="submit" [disabled]="busy()">บันทึก</app-shop-button>
                    <app-shop-button i18n variant="secondary" (pressed)="close()"
                      >ยกเลิก</app-shop-button
                    >
                  </form>
                } @else {
                  <label class="block text-xs font-medium">
                    <ng-container i18n>ย้ายสินค้าไปที่ </ng-container>
                    <select #target class="field-select mt-1 sm:w-64">
                      @for (other of categories.value(); track other.id) {
                        @if (other.id !== category.id) {
                          <option [value]="other.id">
                            {{ path(other, categories.value()) }}
                          </option>
                        }
                      }
                    </select>
                  </label>
                  <app-reason-form
                    warning="หมวดหมู่จะหายไปจากหน้าร้าน และลิงก์เดิมของหมวดนี้จะไม่พบสินค้า"
                    i18n-warning
                    confirmLabel="ยืนยันลบหมวดหมู่"
                    i18n-confirmLabel
                    [busy]="busy()"
                    (confirmed)="remove(category, target.value, $event)"
                    (cancelled)="close()"
                  />
                }
              }
            </li>
          }
        </ol>
      } @else {
        <app-skeleton shape="rows" [count]="6" />
      }
    </div>
  `,
})
export class AdminCategoriesPageComponent {
  private readonly api = inject(AdminApi);

  readonly categories = httpResource<readonly ManagedCategory[]>(() => '/api/v1/admin/categories');
  /** The category whose form is open; an empty id for none. */
  readonly editing = signal<{ readonly action: Action; readonly id: string }>({
    action: 'rename',
    id: '',
  });
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly path = categoryPath;
  private readonly known = computed(() =>
    this.categories.hasValue() ? this.categories.value() : [],
  );
  readonly main = computed(() => this.known().filter(({ parentId }) => parentId === null));

  hasOthersBelow({ id }: ManagedCategory): boolean {
    return this.known().some(({ parentId }) => parentId === id);
  }

  siblingsOf({ parentId }: ManagedCategory): readonly ManagedCategory[] {
    return this.known().filter((other) => other.parentId === parentId);
  }

  open(action: Action, category: ManagedCategory): void {
    this.editing.set({ action, id: category.id });
  }

  close(): void {
    this.editing.set({ action: 'rename', id: '' });
  }

  async create(name: string, slug: string, parentId: string, form: HTMLFormElement): Promise<void> {
    if (await this.run(() => this.api.createCategory(slug.trim(), name.trim(), parentId || null))) {
      form.reset();
    }
  }

  rename(category: ManagedCategory, name: string): Promise<boolean> {
    return this.run(() => this.api.renameCategory(category.id, name.trim()));
  }

  move(category: ManagedCategory, parentId: string): Promise<boolean> {
    return this.run(() => this.api.moveCategory(category.id, parentId || null));
  }

  /** With the one before or after it on the same level; those below stay with theirs. */
  swap(category: ManagedCategory, step: -1 | 1): Promise<boolean> {
    const siblings = this.siblingsOf(category);
    const other = siblings[siblings.indexOf(category) + step];
    const ids = this.known().map(({ id }) =>
      id === category.id ? other.id : id === other.id ? category.id : id,
    );
    return this.run(() => this.api.reorderCategories(ids));
  }

  remove(category: ManagedCategory, moveProductsTo: string, reason: string): Promise<boolean> {
    return this.run(() => this.api.deleteCategory(category.id, moveProductsTo, reason));
  }

  private async run(action: () => Promise<unknown>): Promise<boolean> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
      this.close();
      return true;
    } catch (error) {
      this.error.set(problemMessage(error));
      return false;
    } finally {
      this.busy.set(false);
      this.categories.reload();
    }
  }
}
