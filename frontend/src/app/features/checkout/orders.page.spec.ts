import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Order } from '../../core/api/api.models';
import { OrdersPageComponent } from './orders.page';

function order(id: string, extra: Partial<Order>): Order {
  return {
    id,
    checkoutId: 'c1',
    shopName: id,
    status: 'PAID',
    cancelReason: null,
    refundStatus: null,
    subtotal: 10,
    shippingFee: 0,
    productDiscount: 0,
    shippingDiscount: 0,
    total: 10,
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
    expect(actions).toEqual(['ยกเลิกและขอคืนเงิน', 'ได้รับสินค้าแล้ว', '', '', '', 'ขอคืนเงินอีกครั้ง']);
    expect(fixture.nativeElement.textContent).toContain('ร้านไม่ได้จัดส่งภายในเวลาที่กำหนด');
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

  it('needs no choice for an order that the wallet paid', async () => {
    await show(order('paid', {}));
    fixture.componentInstance.startCancelling(order('paid', {}));
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/payments/c1')
      .flush({ fromWallet: true });
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelectorAll('select')).toHaveLength(0);
    expect(fixture.nativeElement.textContent).toContain('เงินจะคืนเข้ากระเป๋าเงิน');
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
});
