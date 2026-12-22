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
    const result = TestBed.inject(ShopApi).setUserBlocked('u1', true);
    http.expectOne('/api/v1/auth/csrf').flush({});
    const write = http.expectOne('/api/v1/admin/users/u1/block');
    expect(write.request.method).toBe('PATCH');
    expect(write.request.body).toEqual({ blocked: true });
    write.flush({});
    await result;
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

  it('prefers field errors, then the problem detail', () => {
    const failure = (status: number, error: unknown) =>
      problemMessage(new HttpErrorResponse({ status, error }));
    expect(failure(400, { detail: 'Invalid', errors: { phone: 'is invalid' } })).toBe(
      'phone: is invalid',
    );
    expect(failure(409, { detail: 'Already reviewed' })).toBe('Already reviewed');
    expect(failure(500, null)).toContain('500');
  });
});
