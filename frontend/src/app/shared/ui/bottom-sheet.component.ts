import {
  ChangeDetectionStrategy,
  Component,
  effect,
  ElementRef,
  input,
  model,
  viewChild,
} from '@angular/core';

/**
 * A panel that comes up from the bottom of the screen, over the page. The browser keeps the focus inside, closes it with
 * Escape, and gives the focus back.
 */
@Component({
  selector: 'app-bottom-sheet',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <!-- The click is only for beside the panel. With the keyboard, Escape does the same -->
    <!-- eslint-disable-next-line @angular-eslint/template/click-events-have-key-events, @angular-eslint/template/interactive-supports-focus -->
    <dialog
      #dialog
      [attr.aria-label]="heading()"
      class="fixed inset-x-0 top-auto bottom-0 m-0 mx-auto w-full max-w-xl translate-y-0 rounded-t-2xl border border-b-0 border-border-subtle bg-surface-card text-ink-primary shadow-xl transition-transform duration-200 backdrop:bg-black/50 motion-reduce:transition-none starting:open:translate-y-full"
      (close)="open.set(false)"
      (click)="closeOutside($event)"
    >
      @if (open()) {
        <div class="flex max-h-[85dvh] flex-col pb-[env(safe-area-inset-bottom)]">
          <div class="flex items-center justify-between gap-2 border-b border-border-subtle p-4">
            <h2 class="font-bold">{{ heading() }}</h2>
            <button
              type="button"
              class="-m-2 p-2 leading-none text-ink-muted hover:text-ink-primary"
              ariaLabel="ปิด"
              i18n-ariaLabel
              (click)="open.set(false)"
            >
              ✕
            </button>
          </div>
          <div class="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
            <ng-content />
          </div>
        </div>
      }
    </dialog>
  `,
})
export class BottomSheetComponent {
  readonly heading = input.required<string>();
  readonly open = model.required<boolean>();

  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  constructor() {
    effect(() => {
      const dialog = this.dialog().nativeElement;
      if (this.open() && !dialog.open) {
        dialog.showModal();
      } else if (!this.open() && dialog.open) {
        dialog.close();
      }
    });
  }

  /** The dialog itself is only hit beside what is in it. */
  closeOutside(event: Event): void {
    if (event.target === this.dialog().nativeElement) {
      this.open.set(false);
    }
  }
}
