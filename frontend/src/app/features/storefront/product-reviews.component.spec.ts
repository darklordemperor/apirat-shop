import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { ShopRole } from '../../core/auth/auth.models';
import { AuthStore } from '../../core/auth/auth.store';
import { ProductReviewsComponent } from './product-reviews.component';

const REVIEW = {
  id: 'r1',
  reviewerName: 's***i',
  stars: 4,
  text: '<b>Good</b>',
  createdAt: '2026-12-01T00:00:00Z',
  updatedAt: '2026-12-02T00:00:00Z',
  sellerReply: 'Thank <i>you</i>',
  sellerRepliedAt: '2026-12-03T00:00:00Z',
  imageUrls: ['/api/v1/products/pictures/a', '/api/v1/products/pictures/b'],
};

describe('ProductReviewsComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ProductReviewsComponent>;

  const open = async (...roles: ShopRole[]): Promise<HTMLElement> => {
    TestBed.inject(AuthStore).setSessionForTest({
      authenticated: roles.length > 0,
      user: { id: 'u1', username: 'c', displayName: 'C', email: null, roles },
    });
    fixture = TestBed.createComponent(ProductReviewsComponent);
    fixture.componentRef.setInput('productId', 'p1');
    fixture.detectChanges();
    http
      .expectOne('/api/v1/products/p1/reviews?page=0')
      .flush({ items: [REVIEW], page: 0, size: 10, totalItems: 1, totalPages: 1 });
    return fixture.nativeElement;
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('shows visitors the reviews as plain text, without a form', async () => {
    const page = await open();
    await fixture.whenStable();
    http.expectNone('/api/v1/products/p1/reviews/mine');
    const review = page.querySelector('[data-testid="review"]')!;
    expect(review.textContent).toContain('<b>Good</b>');
    expect(review.textContent).toContain('(แก้ไขแล้ว)');
    expect(review.querySelector('[data-testid="seller-reply"]')!.textContent).toContain(
      'Thank <i>you</i>',
    );
    expect(review.querySelector('[role="img"]')!.getAttribute('aria-label')).toBe('4 จาก 5 ดาว');
    expect(review.querySelectorAll('a[target="_blank"] img')).toHaveLength(2);
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).not.toContain('ลบรีวิวนี้');
  });

  it('asks for stars before it sends a review, and then says that the rating changed', async () => {
    const page = await open('CUSTOMER');
    http
      .expectOne('/api/v1/products/p1/reviews/mine')
      .flush({ allowed: true, review: null, helpfulIds: [] });
    await fixture.whenStable();
    const component = fixture.componentInstance;
    const changed = vi.fn();
    component.changed.subscribe(changed);

    await component.save('Nice');
    http.expectNone('/api/v1/auth/csrf');
    expect(component.error()).not.toBe('');

    page.querySelectorAll<HTMLInputElement>('input[type="radio"]')[2].click();
    const saving = component.save(' Nice ');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: '/api/v1/products/p1/reviews/mine' });
    expect(request.request.body).toEqual({ stars: 3, text: 'Nice' });
    request.flush({});
    await saving;
    expect(changed).toHaveBeenCalledOnce();
  });

  it('sends chosen pictures after the review, and keeps those that could not be sent', async () => {
    await open('CUSTOMER');
    const own = { allowed: true, review: REVIEW, helpfulIds: [] };
    http.expectOne('/api/v1/products/p1/reviews/mine').flush(own);
    await fixture.whenStable();
    const component = fixture.componentInstance;
    // Without a canvas in the test, the file is chosen already
    const file = new Blob(['x'], { type: 'image/jpeg' });
    vi.stubGlobal('createImageBitmap', () => Promise.reject(new Error('no picture')));
    await component.addPictures([new File([file], 'broken.txt')]);
    expect(component.error()).not.toBe('');
    component['pictures'].update((pictures) => [...pictures, { url: 'blob:1', file }]);
    component.removePicture(0);
    expect(component.pictureUrls()).toEqual(['/api/v1/products/pictures/b', 'blob:1']);

    const saving = component.save('Good');
    const answer = async (method: string, url: string, status = 200) => {
      await vi.waitFor(() => http.expectOne('/api/v1/auth/csrf').flush({}));
      const request = await vi.waitFor(() => http.expectOne({ method, url }));
      request.flush({}, { status, statusText: 'x' });
    };
    await answer('PUT', '/api/v1/products/p1/reviews/mine');
    await answer('DELETE', '/api/v1/products/p1/reviews/mine/pictures/a');
    await answer('POST', '/api/v1/products/p1/reviews/mine/pictures', 503);
    await saving;
    expect(component.error()).not.toBe('');
    await vi.waitFor(() =>
      http.expectOne('/api/v1/products/p1/reviews/mine').flush({
        allowed: true,
        review: { ...REVIEW, imageUrls: ['/api/v1/products/pictures/b'] },
      }),
    );
    await vi.waitFor(() =>
      expect(component.pictureUrls()).toEqual(['/api/v1/products/pictures/b', 'blob:1']),
    );
    vi.unstubAllGlobals();
  });

  it('tells customers who did not buy the product why there is no form', async () => {
    const page = await open('CUSTOMER');
    http
      .expectOne('/api/v1/products/p1/reviews/mine')
      .flush({ allowed: false, review: null, helpfulIds: [] });
    await fixture.whenStable();
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).toContain('เขียนรีวิวได้หลังจากซื้อสินค้านี้');
  });
});
