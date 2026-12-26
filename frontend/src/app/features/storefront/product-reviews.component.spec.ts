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

const PAGE = {
  items: [REVIEW],
  page: 0,
  size: 10,
  totalItems: 1,
  totalPages: 1,
  starCounts: [0, 0, 0, 1, 3],
  pictureCount: 1,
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
    http.expectOne('/api/v1/products/p1/reviews?page=0').flush(PAGE);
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

  it('shows how many stars there are, and only the reviews with a chosen number', async () => {
    const page = await open();
    await fixture.whenStable();
    const bars = () => [
      ...page.querySelectorAll<HTMLButtonElement>('[data-testid="star-counts"] button'),
    ];
    // What is read out is not what is drawn
    expect(bars().map((bar) => bar.textContent!.replace(/\s+/g, ' ').trim())).toEqual([
      '5 ดาว 3 รีวิว5 ★3',
      '4 ดาว 1 รีวิว4 ★1',
      '3 ดาว 0 รีวิว3 ★0',
      '2 ดาว 0 รีวิว2 ★0',
      '1 ดาว 0 รีวิว1 ★0',
    ]);
    expect(bars()[0].querySelectorAll('[aria-hidden="true"]').length).toBe(2);

    bars()[2].click();
    fixture.detectChanges();
    http
      .expectOne('/api/v1/products/p1/reviews?page=0&stars=3')
      .flush({ ...PAGE, items: [], totalItems: 0, totalPages: 0 });
    await fixture.whenStable();
    expect(page.textContent).toContain('ไม่มีรีวิวแบบที่เลือก');
    expect(bars()[2].getAttribute('aria-pressed')).toBe('true');

    page.querySelector<HTMLInputElement>('input[type="checkbox"]')!.click();
    fixture.detectChanges();
    http.expectOne('/api/v1/products/p1/reviews?page=0&stars=3&pictures=true');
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
