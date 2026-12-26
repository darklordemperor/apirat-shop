import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SellerOrdersPageComponent } from './seller-orders.page';

const ORDER = {
  id: 'o1',
  shopName: 'Shop',
  createdAt: '2026-12-22T00:00:00Z',
  items: [{ variantId: 'm', productName: 'Shirt', optionLabel: 'M', quantity: 1 }],
  delivery: { carrier: 'KEX', weightGrams: 100, shipsOn: null },
  exchange: {
    variantId: 'm',
    replacementOptionLabel: 'L',
    quantity: 1,
    reason: 'Too tight',
    status: 'REQUESTED',
    stockReserved: false,
  },
};

describe('SellerOrdersPageComponent', () => {
  it('accepts an exchange only with the stock for it, and then sends the new one', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SellerOrdersPageComponent);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    const show = async (status: string, exchange: object = {}) => {
      const order = { ...ORDER, status, exchange: { ...ORDER.exchange, ...exchange } };
      (await vi.waitFor(() => http.expectOne((r) => r.url === '/api/v1/seller/orders'))).flush({
        items: [{ order, shipTo: null, gift: null, deadline: '2027-01-01T00:00:00Z' }],
        page: 0,
        size: 20,
        totalItems: 1,
        totalPages: 1,
      });
      await fixture.whenStable();
    };
    const button = (text: string) =>
      [...element.querySelectorAll('button')].find((one) => one.textContent.trim() === text)!;

    await show('EXCHANGE_REQUESTED');
    expect(element.textContent).toContain('Shirt M → L × 1');
    expect(button('รับเปลี่ยนสินค้า').disabled).toBe(true);
    fixture.componentInstance.orders.reload();
    await show('EXCHANGE_REQUESTED', { stockReserved: true });
    button('รับเปลี่ยนสินค้า').click();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne('/api/v1/seller/orders/o1/exchange/accept').flush({});
    await show('EXCHANGE_ACCEPTED', { status: 'ACCEPTED' });
    expect(fixture.componentInstance.status()).toBe('EXCHANGE_ACCEPTED');

    element.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    const number = element.querySelector<HTMLInputElement>('app-shipment-form input')!;
    number.value = 'TH0123456';
    number.dispatchEvent(new Event('input'));
    element.querySelector('app-shipment-form form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const sent = http.expectOne('/api/v1/seller/orders/o1/exchange/ship');
    expect(sent.request.body).toEqual({
      shipment: { carrier: 'KEX', trackingNumber: 'TH0123456' },
      restock: false,
    });
    sent.flush({});
  });

  it('cancels an order whose parcel came back unpaid', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SellerOrdersPageComponent);
    fixture.detectChanges();
    const sent = { ...ORDER, status: 'SHIPPED', cash: null, exchange: null, total: 140 };
    const items = [null, { collectedAt: '2026-12-23T00:00:00Z' }, { collectedAt: null }].map(
      (cash, i) => ({ order: { ...sent, id: `o${i}`, cash }, shipTo: null, deadline: null }),
    );
    http
      .expectOne((r) => r.url === '/api/v1/seller/orders')
      .flush({ items, page: 0, size: 20, totalItems: 3, totalPages: 1 });
    await fixture.whenStable();
    const buttons = [...fixture.nativeElement.querySelectorAll('button')].filter((button) =>
      button.textContent.includes('ได้ของคืนแล้ว'),
    );
    expect(buttons).toHaveLength(1);
    buttons[0].click();
    expect(confirm).toHaveBeenCalledOnce();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne('/api/v1/seller/orders/o2/not-accepted').flush({});
    await vi.waitFor(() => expect(fixture.componentInstance.notice()).toContain('กลับเข้าสต็อกแล้ว'));
  });
});
