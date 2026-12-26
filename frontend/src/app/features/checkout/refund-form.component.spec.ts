import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { OrderItem } from '../../core/api/api.models';
import { RefundChoice, RefundFormComponent } from './refund-form.component';

const SHIRT: OrderItem = {
  variantId: 'v1',
  productSlug: 'shirt',
  productName: 'Shirt',
  optionLabel: 'M',
  unitPrice: 100,
  discount: 0,
  quantity: 2,
  imageUrl: null,
};

describe('RefundFormComponent', () => {
  async function show(returnable: readonly OrderItem[]) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(RefundFormComponent);
    fixture.componentRef.setInput('checkoutId', 'c1');
    fixture.componentRef.setInput('confirmLabel', 'Yes');
    fixture.componentRef.setInput('dismissLabel', 'No');
    fixture.componentRef.setInput('returnable', returnable);
    const choices: RefundChoice[] = [];
    fixture.componentInstance.confirmed.subscribe((choice) => choices.push(choice));
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/payments/c1')
      .flush({ fromWallet: true });
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    const type = (field: HTMLInputElement | HTMLTextAreaElement, text: string) => {
      field.value = text;
      field.dispatchEvent(new Event('input'));
    };
    const submit = () => element.querySelector('form')!.dispatchEvent(new Event('submit'));
    return { fixture, element, choices, type, submit };
  }

  it('returns everything unless the customer says less, but never nothing', async () => {
    const { element, choices, type, submit } = await show([SHIRT, { ...SHIRT, variantId: 'v2' }]);
    type(element.querySelector('textarea')!, 'Torn');
    const [first, second] = element.querySelectorAll<HTMLInputElement>('input[type=number]');
    expect([first.value, first.max]).toEqual(['2', '2']);
    submit();
    type(first, '1');
    type(second, '0');
    submit();
    type(first, '');
    submit();
    expect(choices.map((choice) => choice.units)).toEqual([
      [
        { variantId: 'v1', quantity: 2 },
        { variantId: 'v2', quantity: 2 },
      ],
      [{ variantId: 'v1', quantity: 1 }],
    ]);
  });

  it('keeps the chosen number when the orders are loaded again', async () => {
    const { fixture, element, choices, type, submit } = await show([SHIRT]);
    type(element.querySelector('textarea')!, 'Torn');
    type(element.querySelector('input[type=number]')!, '1');
    fixture.componentRef.setInput('returnable', [{ ...SHIRT }]);
    await fixture.whenStable();
    submit();
    expect(choices[0].units).toEqual([{ variantId: 'v1', quantity: 1 }]);
  });

  it('does not ask how many of a single unit, nor anything about units when cancelling', async () => {
    const single = await show([{ ...SHIRT, quantity: 1 }]);
    expect(single.element.querySelector('app-unit-picker')).toBeNull();
    expect(single.element.querySelector('textarea')).not.toBeNull();
    TestBed.resetTestingModule();
    const cancelling = await show([]);
    expect(cancelling.element.querySelector('textarea')).toBeNull();
    cancelling.submit();
    expect(cancelling.choices).toEqual([
      { reason: '', units: [], outcome: 'SUCCESS', toWallet: false },
    ]);
  });
});
