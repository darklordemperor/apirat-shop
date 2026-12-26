import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ReportDownloadComponent, ReportKind } from './report-download.component';

describe('ReportDownloadComponent', () => {
  let http: HttpTestingController;
  let saved: Blob[];

  const open = (kind: ReportKind): ReportDownloadComponent => {
    const fixture = TestBed.createComponent(ReportDownloadComponent);
    fixture.componentRef.setInput('kind', kind);
    fixture.detectChanges();
    return fixture.componentInstance;
  };

  beforeEach(() => {
    saved = [];
    vi.spyOn(URL, 'createObjectURL').mockImplementation((file) => {
      saved.push(file as Blob);
      return 'blob:report';
    });
    vi.spyOn(URL, 'revokeObjectURL').mockReturnValue();
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockReturnValue();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => vi.restoreAllMocks());

  it('writes orders with the time in Thailand and who paid for the discount', async () => {
    const report = open('orders');
    const saving = report.download('2026-12-01', '2026-12-31');
    http.expectOne('/api/v1/seller/orders/report?from=2026-12-01&to=2026-12-31').flush([
      {
        id: 'abcdef12-0000-0000-0000-000000000000',
        createdAt: '2026-12-31T16:59:00Z',
        status: 'COMPLETED',
        products: 'Mug (Blue) x2; Tea x1',
        units: 3,
        subtotal: 300,
        productDiscount: 30,
        shippingFee: 40,
        shippingDiscount: 0,
        discountByShop: true,
        pointsDiscount: 5,
        total: 305,
        refund: null,
        refundStatus: null,
      },
    ]);
    await saving;
    const lines = (await saved[0].text()).split('\r\n');
    expect(lines[1]).toBe(
      'ABCDEF12,2026-12-31 23:59:00,สำเร็จ,Mug (Blue) x2; Tea x1,3,300,30,40,0,ร้าน,5,305,,',
    );
  });

  it('saves no empty file, and asks nothing for a period that ends before it starts', async () => {
    const report = open('earnings');
    await report.download('2026-12-02', '2026-12-01');
    expect(report.message()).toContain('วันเริ่ม');
    const saving = report.download('2026-12-01', '2026-12-02');
    http.expectOne('/api/v1/seller/wallet/report?from=2026-12-01&to=2026-12-02').flush([]);
    await saving;
    expect(report.message()).toContain('ไม่มีรายการ');
    expect(saved).toHaveLength(0);
  });
});
