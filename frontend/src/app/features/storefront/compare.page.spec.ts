import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ComparedProducts } from '../../core/compared-products';
import { CompareButtonComponent } from './compare-button.component';
import { ComparePageComponent } from './compare.page';

function product(slug: string, ...prices: number[]) {
  const material = { name: slug === 'mug' ? 'Material' : 'material', value: `${slug} stuff` };
  return {
    id: slug,
    slug,
    name: slug.toUpperCase(),
    imageUrl: null,
    ratingAverage: null,
    ratingCount: 0,
    specs: slug === 'mug' ? [material, { name: 'Volume', value: '350 ml' }] : [material],
    optionGroups: prices.length > 1 ? [{ name: 'Size', values: ['S', 'L'] }] : [],
    variants: prices.map((price, i) => ({ id: `${slug}${i}`, price })),
    shop: {
      id: 's',
      name: 'Shop',
      mall: false,
      freeShippingFrom: null,
      shippingOptions: [
        { carrier: 'KEX', baseFee: 40, upcountryExtra: 0, remoteExtra: 0, extraKgFee: 0 },
      ],
    },
    preorderShipsOn: null,
  };
}

describe('Comparing products', () => {
  let http: HttpTestingController;
  let compared: ComparedProducts;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    compared = TestBed.inject(ComparedProducts);
  });

  it('shows them next to each other, and drops what is no longer sold', async () => {
    ['gone', 'hat', 'mug'].forEach((slug) => compared.add(slug));
    const fixture = TestBed.createComponent(ComparePageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/products/mug').flush(product('mug', 50));
    http.expectOne('/api/v1/products/hat').flush(product('hat', 90, 120));
    http.expectOne('/api/v1/products/gone').flush(null, { status: 404, statusText: 'Not Found' });
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http
      .expectOne((request) => request.url === '/api/v1/inventory/availability')
      .flush([{ variantId: 'hat1', available: 2 }]);
    await fixture.whenStable();

    const page = fixture.nativeElement as HTMLElement;
    const cells = () =>
      [...page.querySelectorAll('tbody tr')].map((row) =>
        [...row.querySelectorAll('td')].map((cell) => cell.textContent.replace(/\s+/g, ' ').trim()),
      );
    expect(cells()[0]).toEqual(['฿50.00ถูกที่สุด', '฿90.00 – ฿120.00']);
    expect(cells()[2]).toEqual(['แบบเดียว', 'Size: S, L']);
    // The same fact is one line, however the shops write its name
    expect(cells()[3]).toEqual(['mug stuff', 'hat stuff']);
    expect(cells()[4]).toEqual(['350 ml', '–']);
    expect(cells()[5]).toEqual(['สินค้าหมด', 'มีของ']);
    expect(page.textContent).toContain('สินค้า 1 ชิ้นไม่มีขายแล้ว');
    expect(compared.items()).toEqual(['mug', 'hat']);

    page.querySelector<HTMLElement>('thead button')!.click();
    await fixture.whenStable();
    // Alone it is not the cheapest of anything, and nothing is loaded again
    expect(cells()[0]).toEqual(['฿90.00 – ฿120.00']);
    http.verify();
  });

  it('takes four at most', async () => {
    const fixture = TestBed.createComponent(CompareButtonComponent);
    fixture.componentRef.setInput('slug', 'a');
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector('button')!.click();
    expect(compared.items()).toEqual(['a']);
    fixture.detectChanges();
    element.querySelector('button')!.click();
    expect(compared.items()).toEqual([]);

    ['b', 'c', 'd', 'e'].forEach((slug) => compared.add(slug));
    fixture.detectChanges();
    expect(element.querySelector('button')).toBeNull();
    expect(element.querySelector('a')?.textContent).toContain('(4)');
  });
});
