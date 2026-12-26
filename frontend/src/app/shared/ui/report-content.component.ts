import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  signal,
} from '@angular/core';
import { ReportCategory, ReportTarget } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { REPORT_CATEGORIES } from '../report-categories';
import { ShopButtonComponent } from './shop-button.component';

type Step = 'closed' | 'open' | 'sent';

/** Tells the admins about a product, a review or a question. Admins decide themselves, so they do not see it. */
@Component({
  selector: 'app-report-content',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block text-sm empty:hidden' },
  template: `
    @if (!auth.isAdmin()) {
      @switch (step()) {
        @case ('closed') {
          <button
            type="button"
            class="py-1 text-xs font-medium text-ink-muted hover:underline"
            (click)="open()"
          >
            {{ label() }}
          </button>
        }
        @case ('open') {
          <form
            class="mt-2 max-w-xl space-y-3 rounded-xl border border-border-subtle p-3"
            data-testid="report-form"
            (submit)="$event.preventDefault(); send($any(category.value), text.value)"
          >
            <label class="block font-medium">
              <ng-container i18n>มีปัญหาอะไร </ng-container>
              <select #category class="field-select mt-1">
                @for (option of categories; track option[0]) {
                  <option [value]="option[0]">{{ option[1] }}</option>
                }
              </select>
            </label>
            <label class="block font-medium">
              <ng-container i18n>รายละเอียด (ไม่บังคับ) </ng-container>
              <textarea #text class="field-input mt-1" rows="2" maxlength="500"></textarea>
            </label>
            @if (error()) {
              <p class="text-danger" role="alert">{{ error() }}</p>
            }
            <div class="flex gap-2">
              <app-shop-button i18n type="submit" [disabled]="busy()">ส่งรายงาน</app-shop-button>
              <app-shop-button i18n variant="secondary" (pressed)="step.set('closed')">
                ยกเลิก
              </app-shop-button>
            </div>
          </form>
        }
        @case ('sent') {
          <p i18n class="py-1 text-xs font-medium text-brand-primary" role="status">
            ขอบคุณที่แจ้ง ผู้ดูแลระบบจะตรวจสอบ
          </p>
        }
      }
    }
  `,
})
export class ReportContentComponent {
  readonly productId = input.required<string>();
  /** At most one of these. None is for the product itself. */
  readonly reviewId = input<string | null>(null);
  readonly questionId = input<string | null>(null);
  protected readonly auth = inject(AuthStore);
  private readonly api = inject(ShopApi);

  private readonly target = computed<ReportTarget>(() => ({
    productId: this.productId(),
    reviewId: this.reviewId(),
    questionId: this.questionId(),
  }));
  /** Starts again with another product. */
  readonly step = linkedSignal<ReportTarget, Step>({
    source: this.target,
    computation: () => 'closed',
  });
  readonly label = computed(() => {
    if (this.reviewId()) {
      return $localize`รายงานรีวิวนี้`;
    }
    return this.questionId() ? $localize`รายงานคำถามนี้` : $localize`รายงานสินค้านี้`;
  });
  readonly busy = signal(false);
  readonly error = signal('');
  readonly categories = Object.entries(REPORT_CATEGORIES);

  async open(): Promise<void> {
    await this.auth.ensureLoaded();
    if (this.auth.isAuthenticated()) {
      this.error.set('');
      this.step.set('open');
    } else {
      this.auth.loginWithKeycloak();
    }
  }

  async send(category: ReportCategory, text: string): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.reportContent(this.target(), category, text.trim());
      this.step.set('sent');
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
