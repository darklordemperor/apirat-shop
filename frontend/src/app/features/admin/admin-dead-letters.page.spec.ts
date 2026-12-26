import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AdminDeadLettersPageComponent } from './admin-dead-letters.page';

const URL = '/api/v1/admin/dead-letters';

describe('AdminDeadLettersPageComponent', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows each service on its own and sends an event again', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminDeadLettersPageComponent);
    fixture.detectChanges();

    const letter = {
      id: 'd1',
      topic: 'order.created.v1',
      messageKey: 'k1',
      error: 'Database was down',
      failedAt: '2026-12-22T10:00:00Z',
    };
    http.expectOne(`${URL}/order-service`).flush([letter]);
    for (const name of ['mock-payment-service', 'inventory-service', 'user-service']) {
      http.expectOne(`${URL}/${name}`).flush([]);
    }
    // One service that is down must not hide the others
    http
      .expectOne(`${URL}/catalog-service`)
      .flush({}, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Database was down');
    expect(element.querySelectorAll('[role=alert]').length).toBe(1);

    const page = fixture.componentInstance;
    const order = page.services[0];
    vi.spyOn(window, 'confirm').mockReturnValue(false);
    await page.decide(order, letter, 'discard');
    http.expectNone('/api/v1/auth/csrf');

    const replaying = page.decide(order, letter, 'replay');
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne(`${URL}/order-service/d1/replay`).flush(null);
    await replaying;
    fixture.detectChanges();
    http.expectOne(`${URL}/order-service`).flush([]);
    expect(page.error()).toBe('');
  });
});
