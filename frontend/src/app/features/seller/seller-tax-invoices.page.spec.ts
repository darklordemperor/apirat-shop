import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SellerTaxInvoicesPageComponent } from './seller-tax-invoices.page';

describe('SellerTaxInvoicesPageComponent', () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('adds up a month in Thailand and saves it as a file', async () => {
    // In Thailand the new year has begun
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-31T18:00:00Z') });
    const saved: Blob[] = [];
    vi.spyOn(URL, 'createObjectURL').mockImplementation((file) => {
      saved.push(file as Blob);
      return 'blob:invoices';
    });
    vi.spyOn(URL, 'revokeObjectURL').mockReturnValue();
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockReturnValue();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SellerTaxInvoicesPageComponent);
    fixture.detectChanges();
    const url = '/api/v1/seller/orders/tax-invoices';
    http.expectOne(`${url}?from=2027-01-01&to=2027-01-31`).flush([]);

    fixture.componentInstance.move(-1);
    await vi.waitFor(() => {
      fixture.detectChanges();
      const invoice = {
        orderId: 'abcdef12-0000-0000-0000-000000000000',
        number: '2026-000001',
        name: 'Buyer Ltd.',
        taxId: '0105512345678',
        net: 0.1,
        vat: 0.2,
        total: 0.3,
        issuedAt: '2026-12-01T17:00:00Z',
      };
      http
        .expectOne(`${url}?from=2026-12-01&to=2026-12-31`)
        .flush([invoice, { ...invoice, number: '2026-000002', name: '', taxId: '', vat: 0.1 }]);
    });
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    expect(page.querySelectorAll('[data-testid="invoice"]')).toHaveLength(2);
    expect(page.querySelector('[data-testid="vat-sum"]')!.textContent).toContain('0.30');
    expect(page.textContent).toContain('ลูกค้าลบบัญชีแล้ว');

    fixture.componentInstance.download();
    const lines = (await saved[0].text()).split('\r\n');
    expect(lines[1]).toBe(
      '2026-12-02,2026-000001,ABCDEF12,Buyer Ltd.,0-1055-12345-67-8,0.1,0.2,0.3',
    );
  });
});
