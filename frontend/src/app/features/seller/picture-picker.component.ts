import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { ProductImageComponent } from '../../shared/ui/product-image.component';

export const PICTURE_TYPES = 'image/jpeg,image/png,image/webp';

/** Shows a picture with buttons to choose another one or to take it away. */
@Component({
  selector: 'app-picture-picker',
  imports: [ProductImageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'flex items-center gap-4' },
  template: `
    <app-product-image
      [class]="small() ? 'w-14 shrink-0 text-xl' : 'w-32 shrink-0 text-5xl'"
      [name]="name()"
      [url]="url()"
    />
    <div class="space-y-2 text-sm">
      <p class="font-medium">{{ label() }}</p>
      <div class="flex items-center gap-4">
        <!-- The button of a file input is in the language of the browser, so the label is the button -->
        <label
          class="inline-block cursor-pointer rounded-xl border border-border-subtle bg-surface-card px-4 py-2 font-medium focus-within:outline-2 focus-within:outline-brand-primary hover:bg-surface-canvas"
        >
          @if (url()) {
            <ng-container i18n>เปลี่ยนรูป</ng-container>
          } @else {
            <ng-container i18n>เลือกรูป</ng-container>
          }
          <input
            #file
            class="sr-only"
            type="file"
            [attr.aria-label]="chooseLabel()"
            [accept]="types"
            (change)="chosen.emit(file.files?.[0]); file.value = ''"
          />
        </label>
        @if (url()) {
          <button
            i18n
            type="button"
            class="font-medium text-danger hover:underline"
            ariaLabel="ลบ{{ label() }}"
            i18n-ariaLabel
            (click)="cleared.emit()"
          >
            ลบรูป
          </button>
        }
      </div>
      <ng-content />
    </div>
  `,
})
export class PicturePickerComponent {
  readonly label = input.required<string>();
  readonly chooseLabel = computed(() =>
    this.url() ? $localize`เปลี่ยน${this.label()}` : $localize`เลือก${this.label()}`,
  );
  /** Its first letter is shown without a picture. */
  readonly name = input.required<string>();
  readonly url = input.required<string | null>();
  readonly small = input(false);
  readonly chosen = output<File | undefined>();
  readonly cleared = output();
  protected readonly types = PICTURE_TYPES;
}
