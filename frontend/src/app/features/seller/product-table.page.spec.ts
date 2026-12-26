import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ProductTablePageComponent } from './product-table.page';

const PRICES = '/api/v1/seller/products/prices';
const STOCK = '/api/v1/seller/inventory';

const variant = (id: string, price: number) => ({ id, sku: id, price, optionValues: [id] });

describe('ProductTablePageComponent', () => {
  it('saves only what changed, and keeps what was refused', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ProductTablePageComponent);
    fixture.detectChanges();
    const load = async () => {
      (await vi.waitFor(() => http.expectOne((r) => r.method === 'GET' && r.url === PRICES))).flush(
        {
          items: [
            {
              id: 'p1',
              name: 'Shirt',
              version: 3,
              variants: [variant('m', 100), variant('l', 100)],
            },
            { id: 'p2', name: 'Mug', version: 1, variants: [variant('mug', 50)] },
          ],
          page: 0,
          size: 20,
          totalItems: 21,
          totalPages: 2,
        },
      );
      const stock = await vi.waitFor(() =>
        http.expectOne((r) => r.method === 'GET' && r.url === STOCK),
      );
      expect(stock.request.params.getAll('productId')).toEqual(['p1', 'p2']);
      stock.flush(
        ['m', 'l', 'mug'].map((variantId) => ({
          variantId,
          onHand: 5,
          reserved: 1,
          available: 4,
        })),
      );
      await fixture.whenStable();
    };
    await load();
    const page = fixture.componentInstance;
    const type = (label: string, value: string) => {
      const field = fixture.nativeElement.querySelector(`[aria-label="${label}"]`);
      field.value = value;
      field.dispatchEvent(new Event('change'));
    };
    type('ราคา Shirt l', '120');
    type('ราคา Mug mug', '60');
    type('ราคา Mug mug', '50');
    type('คงคลัง Mug mug', '0');
    type('คงคลัง Shirt m', '9');
    expect(page.changed()).toBe(3);

    vi.spyOn(window, 'confirm').mockReturnValue(false);
    page.open(1);
    expect(page.page()).toBe(0);

    const saving = page.save();
    const answer = async (url: string, body: object) => {
      (await vi.waitFor(() => http.expectOne('/api/v1/auth/csrf'))).flush({});
      const request = await vi.waitFor(() => http.expectOne({ method: 'PUT', url }));
      request.flush(body);
      return request.request.body;
    };
    expect(await answer(PRICES, [{ productId: 'p1', code: null }])).toEqual([
      { productId: 'p1', version: 3, variants: [{ id: 'l', price: 120 }] },
    ]);
    expect(
      await answer(STOCK, [
        { variantId: 'm', code: null },
        { variantId: 'mug', code: 'stock-reserved' },
      ]),
    ).toEqual([
      { variantId: 'm', onHand: 9, expectedOnHand: 5 },
      { variantId: 'mug', onHand: 0, expectedOnHand: 5 },
    ]);
    await saving;
    expect(page.edits()).toEqual({ mug: { onHand: 0 } });
    expect(page.problems()['mug']).toContain('จองไว้');
    expect(page.error()).not.toBe('');
    vi.restoreAllMocks();
  });
});
