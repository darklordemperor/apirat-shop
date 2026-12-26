import { Directive, ElementRef, inject, input } from '@angular/core';

const ALLOWED = {
  digits: /^\d*$/,
  decimal: /^[\d.]*$/,
  code: /^[A-Za-z0-9]*$/,
  sku: /^[A-Za-z0-9._/-]*$/,
  tracking: /^[A-Za-z0-9-]*$/,
} as const;

/**
 * Keeps other characters out of a field while typing: `<input appOnly="digits">`. Pasted text may contain
 * spaces, commas and ฿, which are dropped. Validation is still needed: some keyboards cannot be stopped.
 */
@Directive({
  selector: 'input[appOnly]',
  host: { '[attr.inputmode]': 'keyboard()', '(beforeinput)': 'check($event)' },
})
export class OnlyCharactersDirective {
  readonly appOnly = input.required<keyof typeof ALLOWED>();
  private readonly field = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;

  protected keyboard(): string | null {
    return { digits: 'numeric', decimal: 'decimal', code: null, sku: null, tracking: null }[
      this.appOnly()
    ];
  }

  protected check(event: InputEvent): void {
    if (!event.data || ALLOWED[this.appOnly()].test(event.data)) {
      return;
    }
    event.preventDefault();
    const cleaned = event.data.replace(/[\s,฿]/g, '');
    if (!cleaned || !ALLOWED[this.appOnly()].test(cleaned)) {
      return;
    }
    if (this.field.type === 'number') {
      this.field.value = cleaned; // Number fields have no caret to insert at
    } else {
      this.field.setRangeText(
        cleaned,
        this.field.selectionStart ?? 0,
        this.field.selectionEnd ?? 0,
        'end',
      );
    }
    this.field.dispatchEvent(new Event('input', { bubbles: true }));
  }
}
