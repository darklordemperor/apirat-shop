import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  forwardRef,
  signal,
  viewChild,
} from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { groupDigits, subscriberDigits } from '../phone-number';

/** Thai phone number behind a fixed +66. Takes digits only; its value is the national form, "0812345678". */
@Component({
  selector: 'app-phone-input',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class:
      'field-input flex items-center gap-2 focus-within:outline-2 focus-within:outline-brand-primary',
  },
  providers: [
    {
      provide: NG_VALUE_ACCESSOR,
      useExisting: forwardRef(() => PhoneInputComponent),
      multi: true,
    },
  ],
  template: `
    <span aria-hidden="true" class="border-r border-border-subtle pr-2 text-ink-muted">+66</span>
    <input
      #field
      type="tel"
      inputmode="numeric"
      autocomplete="tel-national"
      placeholder="81 234 5678"
      class="min-w-0 flex-1 bg-transparent outline-none"
      [value]="text()"
      [disabled]="disabled()"
      (input)="edit()"
      (blur)="touched()"
    />
  `,
})
export class PhoneInputComponent implements ControlValueAccessor {
  private readonly field = viewChild.required<ElementRef<HTMLInputElement>>('field');
  protected readonly text = signal('');
  protected readonly disabled = signal(false);
  private changed: (value: string) => void = () => undefined;
  protected touched: () => void = () => undefined;

  protected edit(): void {
    const input = this.field().nativeElement;
    const caret = input.selectionStart ?? input.value.length;
    const digitsAfterCaret = input.value.slice(caret).replace(/\D/g, '').length;
    const digits = subscriberDigits(input.value);
    const text = groupDigits(digits);
    // Written directly too: the signal does not change when only a letter was typed
    input.value = text;
    let position = text.length;
    for (let left = digitsAfterCaret; left > 0 && position > 0; position--) {
      if (/\d/.test(text[position - 1])) {
        left--;
      }
    }
    input.setSelectionRange(position, position);
    this.text.set(text);
    this.changed(digits && `0${digits}`);
  }

  writeValue(value: string | null): void {
    this.text.set(groupDigits(subscriberDigits(value ?? '')));
  }

  registerOnChange(changed: (value: string) => void): void {
    this.changed = changed;
  }

  registerOnTouched(touched: () => void): void {
    this.touched = touched;
  }

  setDisabledState(disabled: boolean): void {
    this.disabled.set(disabled);
  }
}
