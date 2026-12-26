import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { ProductEditorPageComponent } from './product-editor.page';

const tick = () => new Promise((resolve) => setTimeout(resolve));

describe('ProductEditorPageComponent', () => {
  it('does not create the product twice when only the picture upload failed', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const page = TestBed.createComponent(ProductEditorPageComponent).componentInstance;
    page.name.set('Mug');
    const row = page.rows()[0];
    page.updateRow(row, { sku: 'MUG' });
    page.updateRow(row, { price: '100' });
    const picture = new Blob(['jpeg'], { type: 'image/jpeg' });
    page.pictures['main'].set({ file: picture, url: 'blob:preview' });

    const answer = async (url: string, method: string, body: object, status = 200) => {
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne({ url, method });
      request.flush(body, { status, statusText: 'Status' });
      await tick();
      return request.request;
    };

    const first = page.save();
    const creation = await answer('/api/v1/seller/products', 'POST', { id: 'p1', version: 0 });
    expect(creation.body.variants).toEqual([
      { sku: 'MUG', price: 100, salePrice: null, optionValues: [] },
    ]);
    expect(creation.body.sale).toBeNull();
    expect(creation.body.specs).toEqual([]);
    // Takes one away that was there
    expect(creation.body.sizeChart).toEqual({ measures: [], rows: [] });
    const upload = await answer('/api/v1/seller/products/p1/picture', 'PUT', {}, 503);
    expect(upload.body).toBe(picture);
    expect(upload.headers.get('Content-Type')).toBe('image/jpeg');
    await first;
    expect(page.error()).not.toBe('');
    expect(navigate).not.toHaveBeenCalled();

    const second = page.save();
    const update = await answer('/api/v1/seller/products/p1', 'PUT', { id: 'p1', version: 1 });
    expect(update.body.version).toBe(0);
    await answer('/api/v1/seller/products/p1/picture', 'PUT', {});
    await second;
    expect(navigate).toHaveBeenCalledWith('/seller');
  });

  it('sends pictures of option values that still exist', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const page = TestBed.createComponent(ProductEditorPageComponent).componentInstance;
    page.groupDrafts.set([{ name: 'สี', valuesText: 'ดำ, ขาว' }]);
    const file = new Blob(['jpeg'], { type: 'image/jpeg' });
    page.pictures['optionEdits'].set({
      ดำ: { file, url: 'blob:1' },
      แดง: { file, url: 'blob:2' },
      ขาว: null,
    });
    expect([page.pictures.optionUrl('ดำ'), page.pictures.optionUrl('ขาว')]).toEqual([
      'blob:1',
      null,
    ]);

    const saving = page.save();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne('/api/v1/seller/products').flush({ id: 'p1', version: 0 });
    await tick();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const upload = http.expectOne(
      (request) => request.url === '/api/v1/seller/products/p1/option-picture',
    );
    expect([upload.request.method, upload.request.params.get('value')]).toEqual(['PUT', 'ดำ']);
    upload.flush({});
    await saving;
    http.expectNone((request) => request.url.endsWith('/option-picture'));
  });

  it('sends the sale with its time zone, and no sale prices without a sale', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const page = TestBed.createComponent(ProductEditorPageComponent).componentInstance;
    page.updateRow(page.rows()[0], { price: '100' });
    page.updateRow(page.rows()[0], { salePrice: '79.5' });
    const sale = {
      ...page.sale(),
      startsAt: '2026-12-24T09:00',
      endsAt: '2026-12-25T09:00',
      quantity: '50',
    };
    const saved = async (onSale: boolean, method: string, url: string) => {
      page.sale.set({ ...sale, active: onSale });
      const saving = page.save();
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne({ method, url });
      request.flush({ id: 'p1', version: 0 });
      await saving;
      const product = request.request.body.product ?? request.request.body;
      return [product.sale, product.variants[0].salePrice];
    };

    expect(await saved(true, 'POST', '/api/v1/seller/products')).toEqual([
      {
        startsAt: new Date('2026-12-24T09:00').toISOString(),
        endsAt: new Date('2026-12-25T09:00').toISOString(),
        quantity: 50,
        perCustomer: null,
      },
      79.5,
    ]);
    expect(await saved(false, 'PUT', '/api/v1/seller/products/p1')).toEqual([null, null]);
  });

  it('sends the day of a pre-order, and none for what the shop has', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(ProductEditorPageComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    const saved = async () => {
      const saving = page.save();
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne(({ url }) => url.startsWith('/api/v1/seller/products'));
      request.flush({ id: 'p1', version: 0 });
      await saving;
      return (request.request.body.product ?? request.request.body).preorderShipsOn;
    };
    expect(await saved()).toBeNull();

    element.querySelector<HTMLInputElement>('app-preorder-fields input')!.click();
    fixture.detectChanges();
    const day = element.querySelector<HTMLInputElement>('app-preorder-fields [type=date]')!;
    expect(day.required).toBe(true);
    day.value = day.min;
    day.dispatchEvent(new Event('input'));
    expect(await saved()).toBe(day.min);
  });

  it('goes on with the further pictures where an error stopped it', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const page = TestBed.createComponent(ProductEditorPageComponent).componentInstance;
    const answer = async (method: string, url: string, body: object, status = 200) => {
      http.expectOne('/api/v1/auth/csrf').flush({});
      http.expectOne({ method, url }).flush(body, { status, statusText: 'x' });
      await tick();
    };
    const product = '/api/v1/seller/products/p1';
    const file = new Blob(['jpeg'], { type: 'image/jpeg' });
    page['saved'] = { id: 'p1', version: 0 } as never;
    page.pictures['more'].set([
      { url: '/api/v1/products/pictures/old' },
      { file, url: 'blob:1' },
      { file, url: 'blob:2' },
    ]);
    page.pictures.remove(0);

    const first = page.save();
    await answer('PUT', product, { id: 'p1', version: 1 });
    await answer('DELETE', `${product}/pictures/old`, {});
    await answer('POST', `${product}/pictures`, { imageUrl: '/new1' });
    await answer('POST', `${product}/pictures`, {}, 503);
    await first;
    expect(page.error()).not.toBe('');
    expect(page.pictures.moreUrls()).toEqual(['/new1', 'blob:2']);

    const second = page.save();
    await answer('PUT', product, { id: 'p1', version: 2 });
    await answer('POST', `${product}/pictures`, { imageUrl: '/new2' });
    await second;
    expect(page.pictures.moreUrls()).toEqual(['/new1', '/new2']);
    expect(navigate).toHaveBeenCalledOnce();
  });

  it('refuses a file that is not a picture', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const page = TestBed.createComponent(ProductEditorPageComponent).componentInstance;

    await page.pictures.choose(new File(['text'], 'notes.txt', { type: 'text/plain' }));

    expect(page.pictures.mainUrl()).toBeNull();
    expect(page.error()).toContain('JPEG');
  });

  it('saves a draft and plans when it goes on sale', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const page = TestBed.createComponent(ProductEditorPageComponent).componentInstance;
    const answer = async (method: string, url: string, body: object | null) => {
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne((r) => r.method === method && r.url === url);
      request.flush(body);
      await tick();
      return request.request;
    };
    const url = '/api/v1/seller/products';
    const draft = { id: 'p1', version: 0, hidden: true, draft: true, publishAt: null };

    page.publishing.set({ from: 'OPEN', at: '' });
    const first = page.save();
    expect((await answer('POST', url, draft)).params.get('draft')).toBe('true');
    await first;

    page.publishing.set({ from: 'TIME', at: '2030-01-31T18:00' });
    const second = page.save();
    await answer('PUT', `${url}/p1`, draft);
    const planned = await answer('PUT', `${url}/p1/hidden`, null);
    const publishAt = new Date('2030-01-31T18:00').toISOString();
    expect(planned.body).toEqual({ hidden: true, publishAt });
    await second;

    // Nothing to change about it any more
    const third = page.save();
    await answer('PUT', `${url}/p1`, { ...draft, publishAt });
    await third;

    page.publishing.set({ from: 'NOW', at: '' });
    const fourth = page.save();
    await answer('PUT', `${url}/p1`, { ...draft, publishAt });
    const shown = await answer('PUT', `${url}/p1/hidden`, null);
    expect(shown.body).toEqual({ hidden: false, publishAt: null });
    await fourth;
  });
});
