import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

const VIDEO_TYPES = 'video/mp4,video/webm';

/** Shows the clip of a product with buttons to choose another one or to take it away. */
@Component({
  selector: 'app-video-picker',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-3 text-sm' },
  template: `
    <div>
      <h2 i18n class="font-bold">วิดีโอสินค้า</h2>
      <p i18n class="text-xs text-ink-muted">ไม่บังคับ คลิปสั้น 1 ไฟล์ แบบ MP4 หรือ WebM ไม่เกิน 15 MB</p>
    </div>
    @if (url(); as address) {
      <video
        class="aspect-square w-60 rounded-xl bg-black"
        controls
        playsinline
        preload="metadata"
        aria-label="วิดีโอสินค้า"
        i18n-aria-label
        [src]="address"
      ></video>
    }
    <div class="flex items-center gap-4">
      <label
        class="inline-block cursor-pointer rounded-xl border border-border-subtle bg-surface-card px-4 py-2 font-medium focus-within:outline-2 focus-within:outline-brand-primary hover:bg-surface-canvas"
      >
        @if (url()) {
          <ng-container i18n>เปลี่ยนวิดีโอ</ng-container>
        } @else {
          <ng-container i18n>เลือกวิดีโอ</ng-container>
        }
        <input
          #file
          class="sr-only"
          type="file"
          [accept]="types"
          (change)="chosen.emit(file.files?.[0]); file.value = ''"
        />
      </label>
      @if (url()) {
        <button
          i18n
          type="button"
          class="py-1 font-medium text-danger hover:underline"
          (click)="cleared.emit()"
        >
          ลบวิดีโอ
        </button>
      }
    </div>
  `,
})
export class VideoPickerComponent {
  readonly url = input.required<string | null>();
  readonly chosen = output<File | undefined>();
  readonly cleared = output();
  protected readonly types = VIDEO_TYPES;
}
