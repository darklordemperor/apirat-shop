import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, linkedSignal, signal } from '@angular/core';
import { AutoReply, DayOfWeek } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const DAYS: readonly { readonly day: DayOfWeek; readonly label: string }[] = [
  { day: 'MONDAY', label: $localize`จันทร์` },
  { day: 'TUESDAY', label: $localize`อังคาร` },
  { day: 'WEDNESDAY', label: $localize`พุธ` },
  { day: 'THURSDAY', label: $localize`พฤหัสบดี` },
  { day: 'FRIDAY', label: $localize`ศุกร์` },
  { day: 'SATURDAY', label: $localize`เสาร์` },
  { day: 'SUNDAY', label: $localize`อาทิตย์` },
];
const NEW: AutoReply = {
  text: '',
  openDays: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
  opensAt: '09:00',
  closesAt: '18:00',
};

/** What the shop answers by itself outside its opening hours. */
@Component({
  selector: 'app-auto-reply',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block text-sm' },
  template: `
    @if (saved.hasValue()) {
      <form
        class="space-y-3"
        (submit)="$event.preventDefault(); save(text.value, opens.value, closes.value)"
      >
        <p i18n class="text-ink-muted">
          เมื่อลูกค้าทักมานอกเวลาทำการหรือในวันพักร้าน ระบบส่งข้อความนี้ให้หนึ่งครั้ง แล้วเว้นอย่างน้อย 6 ชั่วโมง
        </p>
        <label class="block font-medium">
          <ng-container i18n>ข้อความ </ng-container>
          <textarea
            #text
            rows="3"
            required
            maxlength="500"
            class="field-input mt-1"
            [value]="current().text"
          ></textarea>
        </label>
        <fieldset>
          <legend i18n class="font-medium">วันที่เปิดร้าน</legend>
          <div class="mt-1 flex flex-wrap gap-x-4 gap-y-1">
            @for (item of days; track item.day) {
              <label class="flex items-center gap-1.5 py-1">
                <input
                  type="checkbox"
                  [checked]="open().has(item.day)"
                  (change)="toggle(item.day)"
                />
                {{ item.label }}
              </label>
            }
          </div>
        </fieldset>
        <div class="flex flex-wrap gap-3">
          <label class="font-medium">
            <ng-container i18n>เปิด </ng-container>
            <input
              #opens
              type="time"
              required
              class="field-input mt-1 w-32"
              [value]="current().opensAt.slice(0, 5)"
            />
          </label>
          <label class="font-medium">
            <ng-container i18n>ปิด </ng-container>
            <input
              #closes
              type="time"
              required
              class="field-input mt-1 w-32"
              [value]="current().closesAt.slice(0, 5)"
            />
          </label>
        </div>
        @if (notice()) {
          <p class="font-medium text-brand-primary" role="status">{{ notice() }}</p>
        }
        @if (error()) {
          <p class="text-danger" role="alert">{{ error() }}</p>
        }
        <div class="flex flex-wrap gap-2">
          <app-shop-button i18n type="submit" [disabled]="busy()">บันทึก</app-shop-button>
          @if (saved.value().setting) {
            <app-shop-button i18n variant="secondary" [disabled]="busy()" (pressed)="stop()">
              เลิกตอบอัตโนมัติ
            </app-shop-button>
          }
        </div>
      </form>
    } @else if (saved.error()) {
      <p class="text-danger" role="alert">{{ message(saved.error()) }}</p>
    } @else {
      <app-skeleton shape="form" [count]="2" />
    }
  `,
})
export class AutoReplyComponent {
  private readonly api = inject(SellerApi);
  readonly days = DAYS;
  readonly saved = httpResource<{ readonly setting: AutoReply | null }>(
    () => '/api/v1/seller/conversations/auto-reply',
  );
  readonly current = linkedSignal(
    () => (this.saved.hasValue() && this.saved.value().setting) || NEW,
  );
  readonly open = linkedSignal<ReadonlySet<DayOfWeek>>(() => new Set(this.current().openDays));
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  readonly message = problemMessage;

  toggle(day: DayOfWeek): void {
    this.open.update((days) => {
      const changed = new Set(days);
      if (!changed.delete(day)) {
        changed.add(day);
      }
      return changed;
    });
  }

  async save(text: string, opensAt: string, closesAt: string): Promise<void> {
    if (this.open().size === 0) {
      this.notice.set('');
      this.error.set($localize`เลือกวันที่เปิดร้านอย่างน้อย 1 วัน`);
      return;
    }
    const openDays = DAYS.map(({ day }) => day).filter((day) => this.open().has(day));
    await this.store({ text: text.trim(), openDays, opensAt, closesAt });
  }

  stop(): Promise<void> {
    return this.store(null);
  }

  private async store(setting: AutoReply | null): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    try {
      await this.api.saveAutoReply(setting);
      this.saved.set({ setting });
      this.notice.set(setting ? $localize`บันทึกข้อความอัตโนมัติแล้ว` : $localize`เลิกตอบอัตโนมัติแล้ว`);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
