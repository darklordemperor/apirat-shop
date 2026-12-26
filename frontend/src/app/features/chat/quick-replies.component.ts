import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { QuickReplies } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

/** What the shop often answers. Pressing one puts it into the message; the whole shop shares the list. */
@Component({
  selector: 'app-quick-replies',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block max-h-60 overflow-y-auto' },
  template: `
    @if (editing(); as texts) {
      <form class="space-y-2" (submit)="$event.preventDefault(); save()">
        @for (text of texts; track $index) {
          <div class="flex items-start gap-2">
            <textarea
              rows="2"
              required
              maxlength="500"
              class="field-input min-w-0 flex-1 resize-none"
              ariaLabel="ข้อความตอบด่วน {{ $index + 1 }}"
              i18n-ariaLabel
              [value]="text"
              (change)="change($index, $any($event.target).value)"
            ></textarea>
            <button
              i18n
              type="button"
              class="py-2 font-medium text-danger hover:underline"
              ariaLabel="ลบข้อความตอบด่วน {{ $index + 1 }}"
              i18n-ariaLabel
              (click)="remove($index)"
            >
              ลบ
            </button>
          </div>
        } @empty {
          <p i18n class="text-ink-muted">เช่น เวลาส่งของ วิธีวัดไซซ์ หรือคำขอบคุณ</p>
        }
        @if (error()) {
          <p class="text-danger" role="alert">{{ error() }}</p>
        }
        <div class="flex flex-wrap gap-2">
          @if (texts.length < max) {
            <app-shop-button i18n variant="secondary" (pressed)="add()"
              >+ เพิ่มข้อความ</app-shop-button
            >
          }
          <app-shop-button i18n type="submit" [disabled]="saving()">บันทึก</app-shop-button>
          <app-shop-button i18n variant="secondary" (pressed)="editing.set(null)"
            >ยกเลิก</app-shop-button
          >
        </div>
      </form>
    } @else if (replies.hasValue()) {
      <ul class="space-y-1">
        @for (text of replies.value().texts; track $index) {
          <li>
            <button
              type="button"
              class="w-full rounded-xl border border-border-subtle px-3 py-1.5 text-left hover:border-brand-primary"
              data-testid="quick-reply"
              (click)="chosen.emit(text)"
            >
              <span class="line-clamp-2 whitespace-pre-line">{{ text }}</span>
            </button>
          </li>
        } @empty {
          <li i18n class="text-ink-muted">ยังไม่มีข้อความตอบด่วน</li>
        }
      </ul>
      <button
        i18n
        type="button"
        class="mt-1 py-1 font-medium text-brand-primary hover:underline"
        (click)="edit(replies.value().texts)"
      >
        เพิ่มหรือแก้ไขข้อความ
      </button>
    } @else if (replies.error()) {
      <p class="text-danger" role="alert">{{ message(replies.error()) }}</p>
    } @else {
      <app-skeleton shape="lines" [count]="3" />
    }
  `,
})
export class QuickRepliesComponent {
  private readonly api = inject(SellerApi);
  /** As in catalog-service. */
  readonly max = 20;
  readonly chosen = output<string>();

  readonly replies = httpResource<QuickReplies>(() => '/api/v1/seller/conversations/quick-replies');
  /** Null while nothing is edited. */
  readonly editing = signal<readonly string[] | null>(null);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  edit(texts: readonly string[]): void {
    this.error.set('');
    this.editing.set(texts.length > 0 ? texts : ['']);
  }

  add(): void {
    this.editing.update((texts) => [...(texts ?? []), '']);
  }

  change(index: number, text: string): void {
    this.editing.update((texts) => texts!.map((other, i) => (i === index ? text : other)));
  }

  remove(index: number): void {
    this.editing.update((texts) => texts!.filter((_, i) => i !== index));
  }

  async save(): Promise<void> {
    const texts = this.editing()!.map((text) => text.trim());
    this.saving.set(true);
    this.error.set('');
    try {
      await this.api.saveQuickReplies({ texts });
      this.replies.set({ texts });
      this.editing.set(null);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.saving.set(false);
    }
  }
}
