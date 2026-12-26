import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { SellerReviewsPageComponent } from './seller-reviews.page';

const REVIEW = {
  id: 'r1',
  reviewerName: 's***i',
  stars: 2,
  text: 'Late',
  createdAt: '2026-12-01T00:00:00Z',
  updatedAt: '2026-12-01T00:00:00Z',
  sellerReply: null,
  sellerRepliedAt: null,
  imageUrls: [],
  helpfulCount: 0,
};

describe('SellerReviewsPageComponent', () => {
  let http: HttpTestingController;

  const page = (sellerReply: string | null) => ({
    items: [{ review: { ...REVIEW, sellerReply }, productName: 'Mug', productSlug: 'mug-1' }],
    page: 0,
    size: 20,
    totalItems: 1,
    totalPages: 1,
  });

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('sends a reply, and then offers to change or remove it', async () => {
    const fixture = TestBed.createComponent(SellerReviewsPageComponent);
    fixture.detectChanges();
    const url = '/api/v1/seller/reviews?unanswered=false&page=0';
    http.expectOne(url).flush(page(null));
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.querySelector('li a')!.getAttribute('href')).toBe('/products/mug-1');

    root.querySelector('textarea')!.value = '  ';
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectNone('/api/v1/auth/csrf');
    root.querySelector('textarea')!.value = ' Sorry ';
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: '/api/v1/seller/reviews/r1/reply' });
    expect(request.request.body).toEqual({ text: 'Sorry' });
    request.flush(null);
    await vi.waitFor(() => http.expectOne(url).flush(page('Sorry')));
    await fixture.whenStable();
    expect(root.querySelector('form')).toBeNull();

    [...root.querySelectorAll('button')]
      .find((button) => button.textContent!.includes('ลบคำตอบ'))!
      .click();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne({ method: 'DELETE', url: '/api/v1/seller/reviews/r1/reply' }).flush(null);
  });
});
