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
    page.newPicture.set({ file: picture, url: 'blob:preview' });

    const answer = async (url: string, method: string, body: object, status = 200) => {
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne({ url, method });
      request.flush(body, { status, statusText: 'Status' });
      await tick();
      return request.request;
    };

    const first = page.save();
    const creation = await answer('/api/v1/seller/products', 'POST', { id: 'p1', version: 0 });
    expect(creation.body.variants).toEqual([{ sku: 'MUG', price: 100, optionValues: [] }]);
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

  it('refuses a file that is not a picture', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const page = TestBed.createComponent(ProductEditorPageComponent).componentInstance;

    await page.choosePicture(new File(['text'], 'notes.txt', { type: 'text/plain' }));

    expect(page.newPicture()).toBeNull();
    expect(page.error()).toContain('JPEG');
  });
});
