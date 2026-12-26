import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MissedSearch, SynonymGroup } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin-api';
import { problemMessage } from '../../core/api/problem';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** What customers do not find, and the words that help them find it. */
@Component({
  selector: 'app-admin-search-page',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-5 text-sm">
      <section class="space-y-3" aria-labelledby="synonyms-heading">
        <h2 i18n id="synonyms-heading" class="text-base font-bold">คำพ้อง</h2>
        <form
          class="panel space-y-2"
          (submit)="$event.preventDefault(); save(words.value)"
          data-testid="synonyms-form"
        >
          <label class="block text-xs font-medium">
            @if (editing()) {
              <ng-container i18n>แก้กลุ่มคำ คั่นด้วยเครื่องหมายจุลภาค </ng-container>
            } @else {
              <ng-container i18n>คำที่แปลว่าสิ่งเดียวกัน คั่นด้วยเครื่องหมายจุลภาค </ng-container>
            }
            <input
              #words
              class="field-input mt-1"
              required
              maxlength="520"
              placeholder="เช่น มือถือ, โทรศัพท์, smartphone"
              i18n-placeholder
              [value]="draft()"
              (input)="draft.set(words.value)"
            />
          </label>
          <p i18n class="text-xs text-ink-muted">
            ลูกค้าที่ค้นด้วยคำใดคำหนึ่งจะเจอสินค้าของทุกคำในกลุ่ม ใส่ได้ 2–10 คำ
          </p>
          @if (error()) {
            <p class="text-danger" role="alert">{{ error() }}</p>
          }
          <div class="flex gap-2">
            <app-shop-button i18n type="submit" [disabled]="busy()">บันทึกคำพ้อง</app-shop-button>
            @if (editing()) {
              <app-shop-button i18n variant="secondary" (pressed)="edit('', '')"
                >ยกเลิก</app-shop-button
              >
            }
          </div>
        </form>
        @if (synonyms.error()) {
          <p class="panel text-danger" role="alert">{{ message(synonyms.error()) }}</p>
        } @else if (synonyms.hasValue()) {
          <ul class="space-y-2">
            @for (group of synonyms.value(); track group.id) {
              @let text = group.words.join(', ');
              <li class="panel flex flex-wrap items-center gap-x-4 gap-y-1" data-testid="synonyms">
                <p class="min-w-0 flex-1 basis-60 break-words">{{ text }}</p>
                <div class="flex gap-4 font-medium text-brand-primary">
                  <button
                    i18n
                    type="button"
                    class="py-1 hover:underline"
                    ariaLabel="แก้ไข {{ text }}"
                    i18n-ariaLabel
                    (click)="edit(group.id, text); words.focus()"
                  >
                    แก้ไข
                  </button>
                  <button
                    i18n
                    type="button"
                    class="py-1 text-danger hover:underline disabled:opacity-40"
                    ariaLabel="ลบ {{ text }}"
                    i18n-ariaLabel
                    [disabled]="busy()"
                    (click)="remove(group)"
                  >
                    ลบ
                  </button>
                </div>
              </li>
            } @empty {
              <li i18n class="panel text-center text-ink-muted">ยังไม่มีคำพ้อง</li>
            }
          </ul>
        } @else {
          <app-skeleton shape="rows" [count]="3" />
        }
      </section>

      <section class="space-y-3" aria-labelledby="missed-heading">
        <div>
          <h2 i18n id="missed-heading" class="text-base font-bold">คำที่ลูกค้าค้นแล้วไม่เจอ</h2>
          <p i18n class="text-xs text-ink-muted">30 วันล่าสุด นับเฉพาะลูกค้าที่เข้าสู่ระบบ คนละครั้ง</p>
        </div>
        @if (missed.error()) {
          <p class="panel text-danger" role="alert">{{ message(missed.error()) }}</p>
        } @else if (missed.hasValue()) {
          <ul class="panel divide-y divide-border-subtle">
            @for (search of missed.value(); track search.term) {
              <li class="flex flex-wrap items-center gap-x-4 py-1" data-testid="missed">
                <span class="min-w-0 flex-1 basis-40 font-medium break-words">{{
                  search.term
                }}</span>
                <span i18n class="text-ink-muted">{{ search.customers }} คน</span>
                <button
                  i18n
                  type="button"
                  class="py-1 font-medium text-brand-primary hover:underline"
                  ariaLabel="เพิ่มคำพ้อง {{ search.term }}"
                  i18n-ariaLabel
                  (click)="edit('', search.term + ', '); words.focus()"
                >
                  เพิ่มคำพ้อง
                </button>
              </li>
            } @empty {
              <li i18n class="py-2 text-center text-ink-muted">ลูกค้าเจอทุกอย่างที่ค้น</li>
            }
          </ul>
        } @else {
          <app-skeleton shape="rows" [count]="4" />
        }
      </section>
    </div>
  `,
})
export class AdminSearchPageComponent {
  private readonly api = inject(AdminApi);

  readonly synonyms = httpResource<readonly SynonymGroup[]>(() => '/api/v1/admin/search/synonyms');
  readonly missed = httpResource<readonly MissedSearch[]>(() => '/api/v1/admin/search/missed');
  /** The id of the group in the form; empty for a new one. */
  readonly editing = signal('');
  readonly draft = signal('');
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  edit(id: string, words: string): void {
    this.editing.set(id);
    this.draft.set(words);
    this.error.set('');
  }

  async save(text: string): Promise<void> {
    const words = text
      .split(',')
      .map((word) => word.trim())
      .filter((word) => word !== '');
    if (
      words.length < 2 ||
      words.length > 10 ||
      words.some(({ length }) => length < 2 || length > 50)
    ) {
      this.error.set($localize`ใส่ 2–10 คำ คำละ 2–50 ตัวอักษร คั่นด้วยเครื่องหมายจุลภาค`);
      return;
    }
    if (await this.run(() => this.api.saveSynonyms(words, this.editing() || undefined))) {
      this.edit('', '');
    }
  }

  async remove(group: SynonymGroup): Promise<void> {
    if ((await this.run(() => this.api.deleteSynonyms(group.id))) && this.editing() === group.id) {
      this.edit('', '');
    }
  }

  private async run(action: () => Promise<unknown>): Promise<boolean> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
      return true;
    } catch (error) {
      this.error.set(problemMessage(error));
      return false;
    } finally {
      this.busy.set(false);
      this.synonyms.reload();
      this.missed.reload();
    }
  }
}
