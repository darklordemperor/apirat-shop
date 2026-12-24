import { vi } from 'vitest';
import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { bffCredentialsInterceptor } from '../auth/bff-credentials.interceptor';
import { problemMessage } from './problem';
import { AdminApi } from './admin-api';
import { ShopApi } from './shop-api';

describe('BFF API access', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([bffCredentialsInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('asks for a CSRF token before writing', async () => {
    const result = TestBed.inject(AdminApi).setUserBlocked('u1', true);
    http.expectOne('/api/v1/auth/csrf').flush({});
    const write = http.expectOne('/api/v1/admin/users/u1/block');
    expect(write.request.method).toBe('PATCH');
    expect(write.request.body).toEqual({ blocked: true });
    write.flush({});
    await result;
  });

  it('waits for a payment that is not open yet, but does not repeat other failures', async () => {
    vi.useFakeTimers();
    try {
      const url = '/api/v1/payments/c1/charge';
      const result = TestBed.inject(ShopApi).pay('c1', 'SUCCESS', 'key-1');
      const outcome = expect(result).rejects.toMatchObject({ status: 409 });
      http.expectOne('/api/v1/auth/csrf').flush({});
      http.expectOne(url).flush(null, { status: 404, statusText: 'Not Found' });
      await vi.advanceTimersByTimeAsync(1000);
      const second = http.expectOne(url);
      expect(second.request.headers.get('Idempotency-Key')).toBe('key-1');
      second.flush(null, { status: 409, statusText: 'Conflict' });
      await vi.advanceTimersByTimeAsync(1000);
      await outcome;
    } finally {
      vi.useRealTimers();
    }
  });

  it('sends credentials everywhere except public catalog reads', () => {
    const client = TestBed.inject(HttpClient);
    for (const [url, credentials] of [
      ['/api/v1/products', false],
      ['/api/v1/products/some-slug', false],
      ['/api/v1/categories', false],
      ['/api/v1/seller/products', true],
      ['/api/v1/users/me', true],
    ] as const) {
      client.get(url).subscribe();
      expect(http.expectOne(url).request.withCredentials, url).toBe(credentials);
    }
  });

  it('explains a failure in Thai by its code, its fields or its status, never by the detail', () => {
    const failure = (status: number, error: unknown) =>
      problemMessage(new HttpErrorResponse({ status, error }));
    const type = 'https://apirat.local/errors/price-changed';
    expect(failure(409, { type, detail: 'Prices changed' })).toContain('ราคา');
    const errors = {
      phone: 'is invalid',
      'product.variants[0].price': 'x',
      'variants[1].price': 'x',
    };
    expect(failure(400, { type: 'about:blank', detail: 'Invalid', errors })).toBe(
      'กรุณาตรวจสอบ: เบอร์โทร, ราคา',
    );
    expect(failure(409, { type: 'about:blank', detail: 'Unknown' })).toContain('โหลดหน้าใหม่');
    expect(failure(500, null)).toContain('500');
  });
});
