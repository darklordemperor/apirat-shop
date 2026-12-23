import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { ProductImageComponent } from '../../shared/ui/product-image.component';
import { PICTURE_TYPES } from './picture-picker.component';

/** As in catalog-service. */
export const MAX_MORE_PICTURES = 8;

/** The pictures after the main one, with buttons to add some and to take one away. */
@Component({
  selector: 'app-more-pictures',
  imports: [ProductImageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3 text-sm' },
  template: `
    <div>
      <h2 i18n class="font-bold">รูปเพิ่มเติม</h2>
      <p i18n class="text-xs text-ink-muted">ไม่บังคับ สูงสุด {{ max }} รูป แสดงต่อจากรูปสินค้าตามลำดับที่เพิ่ม</p>
    </div>
    @if (urls().length > 0) {
      <ul class="flex flex-wrap gap-3">
        @for (url of urls(); track url) {
          <li class="w-20 text-center">
            <app-product-image name="" [url]="url" />
            <button
              i18n
              type="button"
              class="mt-1 py-1 font-medium text-danger hover:underline"
              ariaLabel="ลบรูปเพิ่มเติมที่ {{ $index + 1 }}"
              i18n-ariaLabel
              (click)="removed.emit($index)"
            >
              ลบรูป
            </button>
          </li>
        }
      </ul>
    }
    @if (room() > 0) {
      <label
        class="inline-block cursor-pointer rounded-xl border border-border-subtle bg-surface-card px-4 py-2 font-medium focus-within:outline-2 focus-within:outline-brand-primary hover:bg-surface-canvas"
      >
        <ng-container i18n>+ เพิ่มรูป </ng-container>
        <input
          #files
          class="sr-only"
          type="file"
          multiple
          aria-label="เพิ่มรูปเพิ่มเติม"
          i18n-aria-label
          [accept]="types"
          (change)="add(files)"
        />
      </label>
    }
  `,
})
export class MorePicturesComponent {
  readonly urls = input.required<readonly string[]>();
  readonly added = output<readonly File[]>();
  /** The position of the picture. */
  readonly removed = output<number>();
  protected readonly max = MAX_MORE_PICTURES;
  protected readonly types = PICTURE_TYPES;
  protected readonly room = computed(() => MAX_MORE_PICTURES - this.urls().length);

  protected add(input: HTMLInputElement): void {
    this.added.emit([...(input.files ?? [])].slice(0, this.room()));
    input.value = '';
  }
}
