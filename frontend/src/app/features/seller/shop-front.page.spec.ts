import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ShopFrontPageComponent } from './shop-front.page';

const FRONT = '/api/v1/seller/shop/front';
const named = (id: string) => ({ id, name: id, imageUrl: null });

describe('ShopFrontPageComponent', () => {
  it('saves the featured products and groups, and a new cover does not undo typing', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ShopFrontPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/seller/shop').flush({ id: 's1', name: 'Shop' });
    http.expectOne(FRONT).flush({
      coverUrl: '/old',
      featuredProductIds: ['b', 'a'],
      groups: [{ id: 'g1', name: 'New', productIds: ['a', 'gone'] }],
      products: [named('a'), named('b')],
    });
    const offers = await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/products'));
    offers.flush({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 });
    await fixture.whenStable();
    const page = fixture.componentInstance;
    expect(page.featured().map(({ id }) => id)).toEqual(['b', 'a']);

    page.add();
    const added = page.groups()[1].key;
    page.change(added, { name: ' Work ', products: [named('b')] });
    page.moveUp(1);
    page.toggle(added, false);

    const removing = page.removeCover();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne({ method: 'DELETE', url: `${FRONT}/cover` }).flush(null);
    await removing;
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('img[src="/old"]')).toBeNull();
    expect(page.groups()).toHaveLength(2);

    const saving = page.save();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: FRONT });
    expect(request.request.body).toEqual({
      featuredProductIds: ['b', 'a'],
      groups: [
        { id: undefined, name: 'Work', productIds: ['b'] },
        { id: 'g1', name: 'New', productIds: ['a'] },
      ],
    });
    request.flush({}, { status: 409, statusText: 'Conflict' });
    await saving;
    expect(page.error()).not.toBe('');
  });
});
