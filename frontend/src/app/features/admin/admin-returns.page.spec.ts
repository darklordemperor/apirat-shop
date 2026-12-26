import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Order } from '../../core/api/api.models';
import { AdminReturnsPageComponent } from './admin-returns.page';

const ORDER: Order = {
  id: 'o1',
  checkoutId: 'c1',
  shopId: 'shop',

  shopName: 'Shop',
  status: 'RETURN_DISPUTED',
  cancelReason: null,
  refundStatus: null,
  delivery: null,

  shipment: null,
  cash: null,
  exchange: null,
  returnRequest: {
    reason: 'Torn',
    refusal: 'It was fine',
    decision: null,
    requestedAt: '2026-12-22T00:00:00Z',
    items: [],
    refundAmount: 10,
    pointsBack: 0,
    restockedAt: null,

    shipment: null,
  },
  subtotal: 10,
  shippingFee: 0,
  productDiscount: 0,
  shippingDiscount: 0,
  pointsDiscount: 0,
  total: 10,
  createdAt: '2026-12-22T00:00:00Z',
  items: [],
};

describe('AdminReturnsPageComponent', () => {
  it.each([
    ['ให้คืนเงินลูกค้า', true],
    ['ไม่ให้คืน จ่ายเงินร้าน', false],
  ])('shows both sides and sends the decision "%s"', async (label, refund) => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminReturnsPageComponent);
    fixture.detectChanges();
    http
      .expectOne('/api/v1/admin/returns?page=0')
      .flush({ items: [ORDER], page: 0, size: 20, totalItems: 1, totalPages: 1 });
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    expect(page.textContent).toContain('Torn');
    expect(page.textContent).toContain('It was fine');

    const buttons = [...page.querySelectorAll('button')];
    buttons.find((button) => button.textContent?.trim() === label)!.click();
    await fixture.whenStable();
    page.querySelector('input')!.value = 'Photo';
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    await new Promise((resolve) => setTimeout(resolve));
    const request = http.expectOne('/api/v1/admin/returns/o1/decision');
    expect(request.request.body).toEqual({ refund, reason: 'Photo' });
  });
});
