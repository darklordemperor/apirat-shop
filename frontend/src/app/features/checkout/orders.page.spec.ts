import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Order } from '../../core/api/api.models';
import { OrdersPageComponent } from './orders.page';

function order(id: string, extra: Partial<Order>): Order {
  return {
    id,
    checkoutId: 'c1',
    shopId: 'shop',

    shopName: id,
    status: 'PAID',
    cancelReason: null,
    refundStatus: null,
    delivery: null,

    shipment: null,
    returnRequest: null,
    exchange: null,
    subtotal: 10,
    shippingFee: 0,
    productDiscount: 0,
    shippingDiscount: 0,
    pointsDiscount: 0,
    total: 10,
    cash: null,
    createdAt: '2026-12-22T00:00:00Z',
    items: [],
    ...extra,
  };
}

describe('OrdersPageComponent', () => {
  let fixture: ComponentFixture<OrdersPageComponent>;

  async function show(...items: Order[]): Promise<string[]> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    fixture = TestBed.createComponent(OrdersPageComponent);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne((request) => request.url === '/api/v1/orders')
      .flush({ items, page: 0, size: 20, totalItems: items.length, totalPages: 1 });
    await fixture.whenStable();
    const cards: HTMLElement[] = [...fixture.nativeElement.querySelectorAll('[data-testid=order]')];
    return cards.map((card) => card.querySelector('button')?.textContent?.trim() ?? '');
  }

  it('offers only the action that fits each order', async () => {
    const actions = await show(
      order('paid', {}),
      order('shipped', { status: 'SHIPPED' }),
      order('returning', { status: 'RETURN_REQUESTED' }),
      order('returned', { status: 'RETURNED', refundStatus: 'PROCESSING' }),
      order('done', { status: 'COMPLETED' }),
      order('unpaid', { status: 'CANCELLED', cancelReason: 'PAYMENT_EXPIRED' }),
      order('refunded', {
        status: 'CANCELLED',
        cancelReason: 'NOT_SHIPPED',
        refundStatus: 'SUCCEEDED',
      }),
      order('owed', {
        status: 'CANCELLED',
        cancelReason: 'CUSTOMER_CANCELLED',
        refundStatus: 'FAILED',
      }),
    );
    expect(actions).toEqual([
      'ยกเลิกและขอคืนเงิน',
      'ได้รับสินค้าแล้ว',
      'ไม่คืนแล้ว ยืนยันรับสินค้า',
      'ขอคืนเงินอีกครั้ง',
      'ซื้ออีกครั้ง',
      'ซื้ออีกครั้ง',
      'ซื้ออีกครั้ง',
      'ขอคืนเงินอีกครั้ง',
    ]);
    const receipts: HTMLAnchorElement[] = [
      ...fixture.nativeElement.querySelectorAll('a[href$="/receipt"]'),
    ];
    expect(receipts.map((link) => link.getAttribute('href')?.split('/')[2])).toEqual([
      'paid',
      'shipped',
      'returning',
      'returned',
      'done',
      'refunded',
      'owed',
    ]);
    expect(fixture.nativeElement.textContent).toContain('ร้านไม่ได้จัดส่งภายในเวลาที่กำหนด');
  });

  it('has no receipt and asks about no refund before the cash was collected', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    const cash = { collectedAt: null };
    const actions = await show(
      order('confirmed', { cash }),
      order('sent', { status: 'SHIPPED', cash }),
      order('collected', { status: 'SHIPPED', cash: { collectedAt: '2026-12-23T00:00:00Z' } }),
      order('back', { status: 'CANCELLED', cancelReason: 'NOT_ACCEPTED', cash }),
    );
    expect(actions[0]).toBe('ยกเลิกคำสั่งซื้อ');
    const element: HTMLElement = fixture.nativeElement;
    expect(element.querySelector('[data-testid=order-status]')?.textContent).toBe('ยืนยันแล้ว');
    expect(
      [...element.querySelectorAll('[data-testid=cash]')].map((line) => line.textContent.trim()),
    ).toEqual(['เก็บเงินปลายทาง ฿10.00', 'เก็บเงินปลายทาง ฿10.00', 'จ่ายปลายทางแล้ว', 'เก็บเงินปลายทาง']);
    expect(
      [...element.querySelectorAll('a[href$="/receipt"]')].map((link) => link.getAttribute('href')),
    ).toEqual(['/orders/collected/receipt']);

    fixture.componentInstance.refundingId.set('collected');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/payments/c1').flush({ fromWallet: false });
    await fixture.whenStable();
    expect(element.querySelector('app-refund-form')?.textContent).toContain('เพราะจ่ายปลายทาง');
    expect(element.querySelector('app-refund-form select')).toBeNull();

    element.querySelector<HTMLButtonElement>('[data-testid=order] button')!.click();
    http.expectOne('/api/v1/auth/csrf').flush({});
    await vi.waitFor(() => http.expectOne('/api/v1/orders/confirmed/cancel'));
  });

  it('asks where the refund goes, unless the wallet paid', async () => {
    await show(order('paid', {}));
    const http = TestBed.inject(HttpTestingController);
    const card: HTMLElement = fixture.nativeElement.querySelector('[data-testid=order]');
    const start = async (fromWallet: boolean): Promise<void> => {
      card.querySelector('button')!.click();
      await new Promise((resolve) => setTimeout(resolve));
      fixture.detectChanges();
      http.expectOne('/api/v1/payments/c1').flush({ fromWallet });
      await fixture.whenStable();
    };
    await start(false);
    const [destination] = card.querySelectorAll('select');
    expect(card.querySelectorAll('select')).toHaveLength(2);
    destination.value = 'WALLET';
    destination.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(card.querySelectorAll('select')).toHaveLength(1);

    card.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    await new Promise((resolve) => setTimeout(resolve));
    const request = http.expectOne('/api/v1/orders/paid/cancel');
    expect(request.request.body).toEqual({
      simulatedRefundOutcome: 'SUCCESS',
      refundToWallet: true,
    });
  });

  it('goes on to the reviews after the customer confirmed that it arrived', async () => {
    const shipped = order('shipped', { status: 'SHIPPED' });
    await show(shipped);
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    for (const status of [409, 200]) {
      const confirming = fixture.componentInstance.confirmReceived(shipped);
      http.expectOne('/api/v1/auth/csrf').flush({});
      await new Promise((resolve) => setTimeout(resolve));
      http
        .expectOne((request) => request.url.startsWith('/api/v1/orders/shipped/'))
        .flush({}, { status, statusText: 'x' });
      await confirming;
      expect(navigate).toHaveBeenCalledTimes(status === 200 ? 1 : 0);
    }
    expect(navigate).toHaveBeenCalledWith(['/orders', 'shipped', 'review']);
  });

  it('buys an order again, as far as it is still sold', async () => {
    const item = (variantId: string) => ({
      variantId,
      productSlug: variantId,
      productName: `Name ${variantId}`,
      optionLabel: '',
      unitPrice: 10,
      discount: 0,
      quantity: 2,
      imageUrl: null,
    });
    const bought = order('done', { status: 'COMPLETED', items: [item('v1'), item('v2')] });
    await show(bought);
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const again = async (...statuses: number[]): Promise<void> => {
      const buying = fixture.componentInstance.buyAgain(bought);
      for (const status of statuses) {
        http.expectOne('/api/v1/auth/csrf').flush({});
        const request = http.expectOne('/api/v1/cart/items');
        expect(request.request.body.quantity).toBe(2);
        request.flush({}, { status, statusText: 'x' });
        await new Promise((resolve) => setTimeout(resolve));
      }
      await buying;
      fixture.detectChanges();
      http
        .match((request) => request.url === '/api/v1/orders')
        .forEach((request) =>
          request.flush({ items: [bought], page: 0, size: 20, totalItems: 1, totalPages: 1 }),
        );
      await fixture.whenStable();
    };

    await again(200, 404);
    expect(navigate).not.toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('ไม่ได้ขายแล้ว: Name v2');
    expect(fixture.nativeElement.querySelector('a[href="/cart?only=v1"]')).not.toBeNull();

    // Something else went wrong: that is not the same as "not sold any more"
    await again(503);
    expect(fixture.componentInstance.reordered()).toBeNull();
    expect(fixture.componentInstance.error()).not.toBe('');

    await again(200, 200);
    expect(navigate).toHaveBeenCalledWith(['/cart'], { queryParams: { only: 'v1,v2' } });
  });

  it('needs no choice for an order that the wallet paid', async () => {
    await show(order('paid', {}));
    fixture.componentInstance.refundingId.set('paid');
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/payments/c1')
      .flush({ fromWallet: true });
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelectorAll('select')).toHaveLength(0);
    expect(fixture.nativeElement.textContent).toContain('เงินจะคืนเข้ากระเป๋าเงิน');
  });

  it('sends the reason of a return, and why the seller refused it is shown', async () => {
    await show(
      order('shipped', {
        status: 'SHIPPED',
        items: [
          {
            variantId: 'v1',
            productSlug: 'mug',
            productName: 'Mug',
            optionLabel: '',
            unitPrice: 10,
            discount: 0,
            quantity: 1,
            imageUrl: null,
          },
        ],
      }),
      order('disputed', {
        status: 'RETURN_DISPUTED',
        returnRequest: {
          reason: 'Torn',
          refusal: 'It was fine',
          decision: null,
          requestedAt: '2026-12-22T00:00:00Z',
          items: [],
          refundAmount: 100,
          pointsBack: 0,
          restockedAt: null,

          shipment: null,
        },
      }),
    );
    const http = TestBed.inject(HttpTestingController);
    expect(fixture.nativeElement.textContent).toContain('It was fine');
    fixture.componentInstance.refundingId.set('shipped');
    fixture.detectChanges();
    http.expectOne('/api/v1/payments/c1').flush({ fromWallet: false });
    await fixture.whenStable();
    const form: HTMLFormElement = fixture.nativeElement.querySelector('app-refund-form form');
    form.dispatchEvent(new Event('submit'));
    http.expectNone('/api/v1/auth/csrf');

    const reason = form.querySelector('textarea')!;
    reason.value = ' Broken ';
    reason.dispatchEvent(new Event('input'));
    form.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    await new Promise((resolve) => setTimeout(resolve));
    expect(http.expectOne('/api/v1/orders/shipped/return').request.body).toEqual({
      reason: 'Broken',
      items: [{ variantId: 'v1', quantity: 1 }],
      simulatedRefundOutcome: 'SUCCESS',
      refundToWallet: false,
    });
  });

  it('finds an order by number in every state, and lists one state at a time', async () => {
    await show(order('done', { status: 'COMPLETED' }));
    const http = TestBed.inject(HttpTestingController);
    const page = fixture.componentInstance;
    const params = () => {
      fixture.detectChanges();
      const request = http.expectOne((candidate) => candidate.url === '/api/v1/orders');
      request.flush({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 });
      const sent = request.request.params;
      return [sent.get('number'), sent.getAll('status') ?? [], sent.get('page')];
    };

    page.page.set(3);
    page.show(page.tabs[1]);
    expect(params()).toEqual(['', ['PENDING_STOCK', 'PENDING_PAYMENT'], '0']);
    page.search(' #A1B2C3D4 ');
    expect(params()).toEqual(['A1B2C3D4', [], '0']);
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('ไม่พบคำสั่งซื้อที่ค้นหา');
  });

  it('identifies each order and tells its states apart by colour', async () => {
    await show(
      order('a1b2c3d4-0000-4000-8000-000000000000', {}),
      order('done', { status: 'COMPLETED' }),
      order('owed', { status: 'CANCELLED', refundStatus: 'FAILED' }),
    );
    const card: HTMLElement = fixture.nativeElement.querySelector('[data-testid=order]');
    expect(card.textContent).toContain('A1B2C3D4');
    expect(card.textContent).toContain('2569');
    const states: HTMLElement[] = [
      ...fixture.nativeElement.querySelectorAll(
        '[data-testid=order-status], [data-testid=refund-status]',
      ),
    ];
    expect(new Set(states.map((state) => state.className)).size).toBe(4);
  });

  it('asks for another variant that costs the same and is in stock', async () => {
    const item = {
      variantId: 'm',
      productSlug: 'shirt',
      productName: 'Shirt',
      optionLabel: 'M',
      unitPrice: 200,
      quantity: 2,
      imageUrl: null,
      discount: 0,
    };
    await show(order('shipped', { status: 'SHIPPED', items: [item] }));
    const http = TestBed.inject(HttpTestingController);
    const card: HTMLElement = fixture.nativeElement.querySelector('[data-testid=order]');
    [...card.querySelectorAll('button')]
      .find((button) => button.textContent.includes('ขอเปลี่ยนไซซ์หรือแบบ'))!
      .click();
    const variant = (id: string, price: number) => ({ id, price, optionValues: [id] });
    (await vi.waitFor(() => http.expectOne('/api/v1/products/shirt'))).flush({
      preorderShipsOn: null,
      variants: [variant('m', 250), variant('l', 250), variant('xl', 250), variant('xxl', 300)],
    });
    const stock = await vi.waitFor(() =>
      http.expectOne((request) => request.url === '/api/v1/inventory/availability'),
    );
    expect(stock.request.params.getAll('variantIds')).toEqual(['l', 'xl']);
    stock.flush([
      { variantId: 'l', available: 2 },
      { variantId: 'xl', available: 1 },
    ]);
    await fixture.whenStable();
    const select = card.querySelector('select')!;
    expect([...select.options].map((option) => option.value)).toEqual(['', 'l']);

    select.value = 'l';
    select.dispatchEvent(new Event('change'));
    const reason = card.querySelector('textarea')!;
    reason.value = ' Too tight ';
    reason.dispatchEvent(new Event('input'));
    card.querySelector('app-exchange-form form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/orders/shipped/exchange');
    expect(request.request.body).toEqual({
      variantId: 'm',
      replacementVariantId: 'l',
      reason: 'Too tight',
    });
    request.flush({});
  });

  it('shows how an exchange goes on, and lets the customer send the units back once', async () => {
    const exchange = {
      variantId: 'm',
      replacementVariantId: 'l',
      replacementOptionLabel: 'L',
      quantity: 1,
      reason: 'Too tight',
      status: 'ACCEPTED',
      stockReserved: true,
      refusal: null,
      shipment: null,
    } as const;
    await show(
      order('accepted', { status: 'EXCHANGE_ACCEPTED', exchange }),
      order('refused', {
        status: 'SHIPPED',
        exchange: { ...exchange, status: 'REFUSED', refusal: 'Worn already' },
      }),
    );
    const [accepted, refused]: HTMLElement[] = [
      ...fixture.nativeElement.querySelectorAll('[data-testid=order]'),
    ];
    expect(accepted.querySelector('app-shipment-form')).not.toBeNull();
    expect(refused.textContent).toContain('Worn already');
    expect(refused.querySelector('app-shipment-form')).toBeNull();
    expect(refused.textContent).not.toContain('ขอเปลี่ยนไซซ์หรือแบบ');
    expect(refused.textContent).toContain('ขอคืนสินค้า');
  });
});
