import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { SellerQuestionsPageComponent } from './seller-questions.page';

describe('SellerQuestionsPageComponent', () => {
  it('answers a question and shows it', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SellerQuestionsPageComponent);
    fixture.detectChanges();
    const url = '/api/v1/seller/questions?unanswered=false&page=0';
    const page = (answer: string | null) => ({
      items: [
        {
          question: {
            id: 'q1',
            customerName: 's***i',
            text: 'Is it loud?',
            askedAt: '2026-12-01T00:00:00Z',
            answer,
            answeredAt: null,
          },
          productId: 'p1',
          productName: 'Keyboard',
          productSlug: 'keyboard',
        },
      ],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
    });
    http.expectOne(url).flush(page(null));
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    root.querySelector('textarea')!.value = ' No ';
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: '/api/v1/seller/questions/q1/answer' });
    expect(request.request.body).toEqual({ text: 'No' });
    request.flush(null);
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne(url).flush(page('No'));
    });
    await fixture.whenStable();
    expect(root.querySelector('form')).toBeNull();
    expect(root.textContent).toContain('แก้คำตอบ');
  });
});
