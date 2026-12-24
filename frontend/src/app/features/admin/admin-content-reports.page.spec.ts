import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { AdminContentReportsPageComponent } from './admin-content-reports.page';

const PRODUCT = {
  productId: 'p1',
  productName: 'Bag',
  productSlug: 'bag',
  shopName: 'Mugs',
  review: null,
  question: null,
  reports: 2,
  complaints: [{ category: 'FAKE', text: 'Not a real one' }],
  firstReportedAt: '2026-12-23T03:00:00Z',
};
const REVIEW = {
  ...PRODUCT,
  review: {
    id: 'r1',
    reviewerName: 's***i',
    stars: 1,
    text: 'Rude words',
    imageUrls: [],
    helpfulCount: 0,
  },
};
const LIST = '/api/v1/admin/content-reports?page=0';
const page = (items: unknown[]) => ({
  items,
  page: 0,
  size: 20,
  totalItems: items.length,
  totalPages: 1,
});

describe('AdminContentReportsPageComponent', () => {
  it('blocks a reported product and keeps a review', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminContentReportsPageComponent);
    fixture.detectChanges();
    http.expectOne(LIST).flush(page([PRODUCT, REVIEW]));
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    expect(element.textContent).toContain('Not a real one');
    expect(element.textContent).toContain('Rude words');

    const decide = async (article: number, label: string, rest: unknown[]) => {
      const shown = element.querySelectorAll('article')[article];
      [...shown.querySelectorAll('button')]
        .find((button) => button.textContent.trim() === label)!
        .click();
      await fixture.whenStable();
      shown.querySelector('input')!.value = 'Looked at it';
      shown.querySelector('form')!.dispatchEvent(new Event('submit'));
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne('/api/v1/admin/content-reports/decision');
      request.flush(null);
      await vi.waitFor(() => {
        fixture.detectChanges();
        http.expectOne(LIST).flush(page(rest));
      });
      await fixture.whenStable();
      return request.request.body;
    };
    expect(await decide(0, 'ระงับสินค้า', [REVIEW])).toEqual({
      productId: 'p1',
      reviewId: null,
      questionId: null,
      remove: true,
      reason: 'Looked at it',
    });
    expect(await decide(0, 'ไม่มีปัญหา', [])).toEqual({
      productId: 'p1',
      reviewId: 'r1',
      questionId: null,
      remove: false,
      reason: 'Looked at it',
    });
    expect(element.textContent).toContain('ไม่มีเนื้อหาที่ถูกรายงาน');
  });
});
