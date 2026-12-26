import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { AuthStore } from '../../core/auth/auth.store';
import { ProductQuestionsComponent } from './product-questions.component';

const LIST = '/api/v1/products/p1/questions?page=0';
const MINE = '/api/v1/products/p1/questions/mine';
const QUESTION = {
  id: 'q1',
  customerName: 's***i',
  text: 'Is it loud?',
  askedAt: '2026-12-01T00:00:00Z',
  answer: 'No',
  answeredAt: '2026-12-02T00:00:00Z',
};

describe('ProductQuestionsComponent', () => {
  function show(customer: boolean) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: AuthStore,
          useValue: {
            isAuthenticated: signal(customer),
            isCustomer: signal(customer),
            isAdmin: signal(false),
          },
        },
      ],
    });
    const fixture = TestBed.createComponent(ProductQuestionsComponent);
    fixture.componentRef.setInput('productId', 'p1');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http
      .expectOne(LIST)
      .flush({ items: [QUESTION], page: 0, size: 5, totalItems: 1, totalPages: 1 });
    return { fixture, http, element: fixture.nativeElement as HTMLElement };
  }

  it('shows visitors the answers, and asks them to sign in for a question', async () => {
    const { fixture, http, element } = show(false);
    http.expectNone(MINE);
    await fixture.whenStable();
    expect(element.textContent).toContain('Is it loud?');
    expect(element.querySelector('form')).toBeNull();
  });

  it('sends a question and shows it as waiting', async () => {
    const { fixture, http, element } = show(true);
    http.expectOne(MINE).flush([]);
    await fixture.whenStable();
    element.querySelector('textarea')!.value = ' Which layout? ';
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'POST', url: '/api/v1/products/p1/questions' });
    expect(request.request.body).toEqual({ text: 'Which layout?' });
    request.flush(null);
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne(MINE).flush([{ ...QUESTION, id: 'q2', text: 'Which layout?', answer: null }]);
    });
    await fixture.whenStable();
    expect(element.querySelector('[data-testid=waiting-question]')!.textContent).toContain(
      'Which layout?',
    );
    expect(element.querySelector('textarea')!.value).toBe('');
  });
});
