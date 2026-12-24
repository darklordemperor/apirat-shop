import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { vi } from 'vitest';
import { ShopRole } from '../../core/auth/auth.models';
import { AuthStore } from '../../core/auth/auth.store';
import { ProductReviewsComponent } from './product-reviews.component';
import { ReviewFormComponent } from './review-form.component';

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

  it('loads the reviews again after the customer wrote one, and says that the rating changed', async () => {
    const page = await open('CUSTOMER');
    const own = { allowed: true, review: null, helpfulIds: [] };
    http.expectOne('/api/v1/products/p1/reviews/mine').flush(own);
    await fixture.whenStable();
    expect(page.querySelector('form')).not.toBeNull();
    const changed = vi.fn();
    fixture.componentInstance.changed.subscribe(changed);

    const form = fixture.debugElement.query(By.directive(ReviewFormComponent));
    (form.componentInstance as ReviewFormComponent).changed.emit();
    fixture.detectChanges();
    expect(changed).toHaveBeenCalledOnce();
    http.expectOne('/api/v1/products/p1/reviews?page=0');
    http.expectOne('/api/v1/products/p1/reviews/mine');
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
