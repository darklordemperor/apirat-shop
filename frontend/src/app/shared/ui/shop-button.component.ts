import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';

export type ShopButtonVariant = 'primary' | 'secondary' | 'headerGhost';

const BUTTON_VARIANTS: Record<ShopButtonVariant, string> = {
  // Gradient is strictly reserved for header, primary buttons, and banners per Handoff spec
  primary:
    'inline-flex items-center justify-center rounded-xl bg-linear-to-r from-brand-violet to-brand-pink px-4 py-2 text-sm font-semibold text-white shadow-sm transition-opacity hover:opacity-95 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-violet disabled:opacity-50',
  secondary:
    'inline-flex items-center justify-center rounded-xl border border-border-subtle bg-surface-card px-4 py-2 text-sm font-medium text-ink-primary transition-colors hover:bg-surface-canvas focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-violet disabled:opacity-50',
  headerGhost:
    'inline-flex items-center justify-center rounded-xl border border-white/30 bg-white/10 px-3.5 py-1.5 text-sm font-medium text-white transition-colors hover:bg-white/20 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white',
};

@Component({
  selector: 'app-shop-button',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button
      [attr.type]="type()"
      [disabled]="disabled()"
      [class]="buttonClass()"
      (click)="pressed.emit()"
    >
      <ng-content />
    </button>
  `,
})
export class ShopButtonComponent {
  readonly variant = input<ShopButtonVariant>('primary');
  readonly type = input<'button' | 'submit'>('button');
  readonly disabled = input<boolean>(false);
  readonly pressed = output<void>();

  readonly buttonClass = computed(() => BUTTON_VARIANTS[this.variant()]);
}
