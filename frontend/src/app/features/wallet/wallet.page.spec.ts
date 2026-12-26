import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { WalletEntry } from '../../core/api/api.models';
import { SellerEarningsPageComponent } from '../seller/seller-earnings.page';
import { WalletPageComponent } from './wallet.page';

const ENTRY: WalletEntry = {
  kind: 'TOP_UP',
  amount: 500,
  balanceAfter: 500,
  commission: null,
  referenceId: 'a1b2c3d4-0000-4000-8000-000000000000',
  createdAt: '2026-12-22T10:00:00Z',
};

describe('WalletPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<unknown>;
  const text = (): string => fixture.nativeElement.textContent.replace(/\s+/g, ' ');
  const tick = (): Promise<void> => new Promise((resolve) => setTimeout(resolve));

  async function answer(url: string, balance: number, ...items: WalletEntry[]): Promise<void> {
    fixture.detectChanges();
    http.expectOne(url).flush({ balance });
    http
      .expectOne((request) => request.url === `${url}/entries`)
      .flush({ items, page: 0, size: 20, totalItems: items.length, totalPages: 1 });
    await fixture.whenStable();
  }

  async function submit(amount: string): Promise<string> {
    fixture.nativeElement.querySelector('input').value = amount;
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    await tick();
    const request = http.expectOne((sent) => sent.method === 'POST');
    expect(request.request.body).toEqual({ amount: Number(amount), outcome: 'SUCCESS' });
    lastRequest = request;
    return request.request.headers.get('Idempotency-Key')!;
  }
  let lastRequest: ReturnType<HttpTestingController['expectOne']>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('tells money that came in from money that went out', async () => {
    fixture = TestBed.createComponent(WalletPageComponent);
    await answer('/api/v1/wallet', 360, ENTRY, {
      ...ENTRY,
      kind: 'PAYMENT',
      amount: -140,
      balanceAfter: 360,
    });
    expect(text()).toContain('+฿500.00');
    expect(text()).toContain('−฿140.00');
    expect(text()).toContain('คงเหลือ ฿360.00');
  });

  it('repeats a top-up whose answer got lost with the same key', async () => {
    fixture = TestBed.createComponent(WalletPageComponent);
    await answer('/api/v1/wallet', 0);

    const first = await submit('100');
    lastRequest.error(new ProgressEvent('error'));
    await tick();
    await answer('/api/v1/wallet', 100, ENTRY);
    const second = await submit('100');
    expect(second).toBe(first);
    lastRequest.flush({});
    await tick();
    await answer('/api/v1/wallet', 100, ENTRY);
    expect(text()).toContain('เติมเงิน ฿100.00 เรียบร้อย');

    expect(await submit('100')).not.toBe(first);
  });

  it('shows a seller what is still to come and what was received', async () => {
    fixture = TestBed.createComponent(SellerEarningsPageComponent);
    fixture.detectChanges();
    http
      .expectOne('/api/v1/seller/orders/pending-earnings')
      .flush({ sellerAmount: 135, commission: 5 });
    await answer('/api/v1/seller/wallet', 95, {
      ...ENTRY,
      kind: 'SALE',
      amount: 95,
      balanceAfter: 95,
      commission: 5,
    });
    expect(text()).toContain('฿135.00');
    expect(text()).toContain('#A1B2C3D4');
    expect(text()).toContain('หักค่าธรรมเนียมแล้ว ฿5.00');
  });
});
