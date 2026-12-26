import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { Checkout } from '../../core/api/api.models';
import { CheckoutPageComponent } from './checkout.page';

const CHECKOUT = {
  id: 'c1',
  status: 'PENDING_PAYMENT',
  cancelReason: null,
  grandTotal: 140,
  paymentExpiresAt: '2026-12-22T10:15:00Z',
  recipientName: 'Somchai',
  phone: '0812345678',
  address: 'Bangkok',
  orders: [],
} as unknown as Checkout;

describe('CheckoutPageComponent', () => {
  let http: HttpTestingController;
  let balance = 0;
  let fixture: ComponentFixture<CheckoutPageComponent>;
  const text = (): string => fixture.nativeElement.textContent;

  async function show(
    change: Partial<Checkout>,
    withWallet = true,
    state?: object,
  ): Promise<CheckoutPageComponent> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: 'c1' }) } },
        },
      ],
    });
    if (state) {
      Object.assign(TestBed.inject(Router), { currentNavigation: () => ({ extras: { state } }) });
    }
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CheckoutPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/checkout/c1').flush({ ...CHECKOUT, ...change });
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    if (withWallet) {
      http.match('/api/v1/wallet').forEach((request) => request.flush({ balance }));
      await fixture.whenStable();
    }
    return fixture.componentInstance;
  }

  async function pay(page: CheckoutPageComponent, status: string): Promise<void> {
    const paying = page.pay('SUCCESS');
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne((request) => request.url.startsWith('/api/v1/payments')).flush({ status });
    await paying;
    await fixture.whenStable();
  }

  it('waits for the order after a decided payment and hides the pay buttons', async () => {
    const page = await show({});
    expect(text()).toContain('ชำระเงินสำเร็จ');

    await pay(page, 'SUCCEEDED');

    expect(text()).toContain('กำลังยืนยันการชำระเงิน');
    expect(text()).not.toContain('ชำระเงินสำเร็จ');
    expect(page.canCancel()).toBe(false);
  });

  it('lets the customer pay again when the provider did not answer', async () => {
    const page = await show({});

    await pay(page, 'PROCESSING');

    expect(text()).toContain('ผู้ให้บริการไม่ตอบกลับ');
    expect(text()).toContain('ชำระเงินสำเร็จ');
    expect(page.canCancel()).toBe(true);
  });

  it('pays from the wallet only when it holds enough', async () => {
    balance = 139.5;
    await show({});
    const wallet = (): HTMLElement =>
      fixture.nativeElement.querySelector('[data-testid=pay-from-wallet]');
    expect(wallet().textContent).toContain('ขาดอีก ฿0.50');
    expect(wallet().querySelector('button')).toBeNull();

    TestBed.resetTestingModule();
    balance = 140;
    await show({});
    wallet().querySelector('button')!.click();
    http.expectOne('/api/v1/auth/csrf').flush({});
    await new Promise((resolve) => setTimeout(resolve));
    const request = http.expectOne('/api/v1/payments/c1/charge-wallet');
    expect(request.request.headers.get('Idempotency-Key')).toBeTruthy();
    request.flush({ status: 'SUCCEEDED' });
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    expect(text()).toContain('กำลังยืนยันการชำระเงิน');
  });

  it('shows the wallet before its balance is known, so the pay buttons do not move', async () => {
    await show({}, false);
    const wallet: HTMLElement = fixture.nativeElement.querySelector(
      '[data-testid=pay-from-wallet]',
    );
    expect(wallet.querySelector('button')!.disabled).toBe(true);

    http.expectOne('/api/v1/wallet').flush({}, { status: 503, statusText: 'Down' });
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('[data-testid=pay-from-wallet]')).toBeNull();
    expect(text()).toContain('ชำระเงินสำเร็จ');
  });

  it('pays once as it was chosen when the order was confirmed', async () => {
    await show({}, false, { payWith: 'WALLET' });
    expect(text()).toContain('กำลังยืนยันการชำระเงิน');
    http.expectOne('/api/v1/auth/csrf').flush({});
    await new Promise((resolve) => setTimeout(resolve));
    http
      .expectOne('/api/v1/payments/c1/charge-wallet')
      .flush({ type: 'https://x/insufficient-balance' }, { status: 409, statusText: 'Conflict' });
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    // Now the customer decides
    http.expectOne('/api/v1/checkout/c1').flush(CHECKOUT);
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    expect(text()).toContain('ชำระเงินสำเร็จ');
    http.expectNone('/api/v1/auth/csrf');
  });

  it('says what to pay on delivery', async () => {
    await show({ status: 'PAID', cashOnDelivery: true, paymentExpiresAt: null });
    expect(text()).toContain('เตรียมเงิน ฿140.00');
    expect(text()).not.toContain('ชำระเงินเรียบร้อย');
  });

  it('explains why a checkout was cancelled', async () => {
    const page = await show({ status: 'CANCELLED', cancelReason: 'STOCK_TIMEOUT' });

    expect(text()).toContain('ระบบจองสินค้าไม่ตอบกลับ');
    expect(page.canCancel()).toBe(false);
  });
});
