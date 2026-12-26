import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute } from '@angular/router';
import { CouponsPageComponent } from './coupons.page';

describe('CouponsPageComponent', () => {
  it('creates two platform coupons in a row', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { data: { issuer: 'admin' } } } },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const page = TestBed.createComponent(CouponsPageComponent).componentInstance;

    for (const code of ['FIRST', 'SECOND']) {
      page.form.patchValue({ code, discountValue: 10, expiresAt: '2099-01-31T23:59' });
      if (code === 'FIRST') {
        page.form.patchValue({
          minTier: 'SILVER',
          perCustomerLimit: 2,
          startsAt: '2099-01-01T00:00',
        });
      }
      const creating = page.create();
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne({ method: 'POST', url: '/api/v1/admin/coupons' });
      expect(request.request.body).toMatchObject({
        scope: 'ALL',
        minTier: code === 'FIRST' ? 'SILVER' : null,
        terms: {
          code,
          type: 'PRODUCT',
          minSpend: 0,
          maxDiscount: null,
          usageLimit: 100,
          perCustomerLimit: code === 'FIRST' ? 2 : null,
          startsAt: code === 'FIRST' ? new Date('2099-01-01T00:00').toISOString() : null,
        },
      });
      request.flush({});
      await creating;
      expect(page.error()).toBe('');
    }

    const valid = { code: 'THIRD', discountValue: 10, expiresAt: '2099-01-31T23:59' };
    for (const wrong of [
      { code: 'A-1' },
      { discountValue: 0 },
      { discountValue: 1.234 },
      { discountKind: 'PERCENT', discountValue: 101 } as const,
      { usageLimit: 1.5 },
      { perCustomerLimit: 0 },
      { startsAt: '2099-02-01T00:00' },
      { expiresAt: '2020-01-01T00:00' },
    ]) {
      page.form.reset({ minSpend: 0, usageLimit: 100, ...valid, ...wrong });
      await page.create();
      http.expectNone('/api/v1/auth/csrf');
      expect(page.error()).not.toBe('');
    }
  });
});
