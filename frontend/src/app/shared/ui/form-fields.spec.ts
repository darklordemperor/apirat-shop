import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { THAI_PHONE } from '../phone-number';
import { OnlyCharactersDirective } from './only-characters.directive';
import { PhoneInputComponent } from './phone-input.component';

@Component({
  imports: [OnlyCharactersDirective, PhoneInputComponent, ReactiveFormsModule],
  template: `
    <app-phone-input [formControl]="phone" />
    <input id="code" appOnly="code" [formControl]="code" />
    <input id="price" type="number" appOnly="decimal" [formControl]="price" />
  `,
})
class HostComponent {
  readonly phone = new FormControl('');
  readonly code = new FormControl('');
  readonly price = new FormControl<number | null>(null);
}

describe('form fields', () => {
  async function render() {
    const fixture = TestBed.createComponent(HostComponent);
    await fixture.whenStable();
    const field = (selector: string): HTMLInputElement =>
      fixture.nativeElement.querySelector(selector);
    return { fixture, page: fixture.componentInstance, field };
  }

  it.each([
    ['0812345678', '81 234 5678', '0812345678'],
    ['81-234-5678', '81 234 5678', '0812345678'],
    ['+66 81 234 5678', '81 234 5678', '0812345678'],
    ['66812345678', '81 234 5678', '0812345678'],
    ['0661234567', '66 123 4567', '0661234567'],
    ['66 123 45678', '66 123 4567', '0661234567'],
    ['021234567', '2 123 4567', '021234567'],
    ['053123456', '53 123 456', '053123456'],
    ['08abc12', '81 2', '0812'],
    ['0812345678999', '81 234 5678', '0812345678'],
    ['abc', '', ''],
  ])('reads the phone number %s as digits after +66', async (typed, shown, value) => {
    const { page, field } = await render();
    const input = field('app-phone-input input');
    input.value = typed;
    input.dispatchEvent(new Event('input'));
    expect(input.value).toBe(shown);
    expect(page.phone.value).toBe(value);
    expect(THAI_PHONE.test(value)).toBe(value.length >= 9);
  });

  it('shows a stored phone number and keeps the caret while editing the middle', async () => {
    const { fixture, page, field } = await render();
    page.phone.setValue('0812345678');
    await fixture.whenStable();
    const input = field('app-phone-input input');
    expect(input.value).toBe('81 234 5678');
    input.value = '81 24 5678';
    input.setSelectionRange(4, 4);
    input.dispatchEvent(new Event('input'));
    expect(input.value).toBe('81 245 678');
    expect(input.selectionStart).toBe(4);
  });

  it('refuses characters that do not belong in the field, and cleans pasted text', async () => {
    const { page, field } = await render();
    const insert = (selector: string, data: string): boolean =>
      field(selector).dispatchEvent(
        new InputEvent('beforeinput', { data, cancelable: true, bubbles: true }),
      );
    expect(insert('#code', 'A')).toBe(true);
    expect(insert('#code', 'ก')).toBe(false);
    expect(insert('#code', ' shop10 ')).toBe(false);
    expect(page.code.value).toBe('shop10');

    expect(insert('#price', '.')).toBe(true);
    expect(insert('#price', 'e')).toBe(false);
    expect(insert('#price', '-')).toBe(false);
    expect(page.price.value).toBeNull();
    insert('#price', '฿1,290.50');
    expect(page.price.value).toBe(1290.5);
  });
});
