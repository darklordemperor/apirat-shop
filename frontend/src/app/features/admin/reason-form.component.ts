import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

/** Asks for a reason, before something that hurts a seller or a customer. */
@Component({
  selector: 'app-reason-form',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block w-full' },
  template: `
    <form class="space-y-2" (submit)="$event.preventDefault(); submit(reason.value)">
      <p class="text-xs text-danger">{{ warning() }}</p>
      <div class="flex flex-wrap gap-2">
        <input
          #reason
          class="field-input min-w-0 flex-1 basis-60"
          required
          maxlength="500"
          aria-label="เหตุผล"
          i18n-aria-label
          [placeholder]="placeholder()"
        />
        <app-shop-button type="submit" [disabled]="busy()">{{ confirmLabel() }}</app-shop-button>
        <app-shop-button i18n variant="secondary" (pressed)="cancelled.emit()"
          >ยกเลิก</app-shop-button
        >
      </div>
    </form>
  `,
})
export class ReasonFormComponent {
  readonly warning = input.required<string>();
  readonly confirmLabel = input.required<string>();
  readonly placeholder = input($localize`เหตุผล (บันทึกในประวัติการจัดการ)`);
  readonly busy = input(false);
  readonly confirmed = output<string>();
  readonly cancelled = output<void>();

  protected submit(text: string): void {
    const reason = text.trim();
    if (reason) {
      this.confirmed.emit(reason);
    }
  }
}
