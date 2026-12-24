import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { isTaxId } from '../../shared/tax-id';
import { TaxInvoicePageComponent } from './tax-invoice.page';

const URL = '/api/v1/orders/o1/tax-invoice';

describe('TaxInvoicePageComponent', () => {
  it('knows a wrong tax ID by its last digit', () => {
    expect(isTaxId('1101700230708')).toBe(true);
    expect(isTaxId('1101700230705')).toBe(false);
    expect(isTaxId('110170023070')).toBe(false);
  });

  it('asks for the invoice and shows only what the customer kept', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: 'o1' }) } },
        },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(TaxInvoicePageComponent);
    const root: HTMLElement = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/v1/orders/o1').flush({
      order: {
        id: 'o1',
        shopName: 'Mugs',
        status: 'COMPLETED',
        refundStatus: 'SUCCEEDED',
        returnRequest: { items: [{ variantId: 'v1', quantity: 1 }], refundAmount: 90 },
        shippingFee: 40,
        items: [{ variantId: 'v1', productName: 'Mug', unitPrice: 100, quantity: 3, discount: 0 }],
      },
      shipTo: { recipientName: 'Somchai', phone: '0812345678', address: 'Bangkok' },
    });
    http.expectOne(URL).flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();

    const page = fixture.componentInstance;
    expect(page.form.getRawValue()).toEqual({ name: 'Somchai', taxId: '', address: 'Bangkok' });
    page.form.patchValue({ taxId: '1101700230705' });
    await page.issue();
    fixture.detectChanges();
    expect(root.textContent).toContain('เลข 13 หลักไม่ถูกต้อง');

    page.form.patchValue({ taxId: '1101700230708' });
    const issuing = page.issue();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'POST', url: URL });
    const buyer = { name: 'Somchai', taxId: '1101700230708', address: 'Bangkok' };
    expect(request.request.body).toEqual(buyer);
    request.flush({});
    await issuing;
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne(URL).flush({
        ...buyer,
        number: '2026-000001',
        net: 205.61,
        vat: 14.39,
        total: 220,
        issuedAt: '2026-12-24T00:00:00Z',
      });
    });
    await fixture.whenStable();
    expect(root.querySelector('tbody')!.textContent).toContain('฿200.00');
    // The coupon took ฿20 off the two that were kept
    expect(page.discount()).toBe(20);
    expect(root.querySelector('[data-testid=invoice-number]')!.textContent).toBe('2026-000001');
  });
});
