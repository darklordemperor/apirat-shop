import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { Order } from '../../core/api/api.models';
import { ReceiptPageComponent } from './receipt.page';

const ORDER: Order = {
  id: 'a1b2c3d4-0000-4000-8000-000000000000',
  checkoutId: 'c1',
  shopId: 'shop',

  shopName: 'Mugs',
  status: 'COMPLETED',
  cancelReason: null,
  refundStatus: null,
  subtotal: 250,
  shippingFee: 40,
  productDiscount: 25,
  shippingDiscount: 0,
  pointsDiscount: 0,
  cash: null,
  total: 265,
  createdAt: '2026-12-22T00:00:00Z',
  delivery: null,

  shipment: null,
  returnRequest: null,
  exchange: null,
  items: [
    {
      variantId: 'v1',
      productSlug: 'mug',
      productName: 'Mug',
      optionLabel: 'White',
      unitPrice: 125,
      discount: 0,
      quantity: 2,
      imageUrl: null,
    },
  ],
};

describe('ReceiptPageComponent', () => {
  async function show(
    order: Order,
  ): Promise<{ element: HTMLElement; http: HttpTestingController }> {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: ORDER.id }) } },
        },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ReceiptPageComponent);
    fixture.detectChanges();
    http.expectOne(`/api/v1/orders/${ORDER.id}`).flush({
      order,
      shipTo: { recipientName: 'Somchai', phone: '0812345678', address: 'Bangkok' },
    });
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http.match('/api/v1/payments/c1').forEach((request) => request.flush({ fromWallet: true }));
    await fixture.whenStable();
    return { element: fixture.nativeElement, http };
  }

  it('lists what was bought, for whom, and what was paid', async () => {
    const { element } = await show(ORDER);
    for (const part of ['A1B2C3D4', 'Mugs', 'Somchai', '+66 81 234 5678', '฿250.00', '−฿25.00']) {
      expect(element.textContent).toContain(part);
    }
    expect(element.textContent).toContain('กระเป๋าเงิน');
    expect(element.querySelector('[data-testid=receipt-total]')?.textContent).toContain('฿265.00');
    expect(element.querySelector('[data-testid=receipt-refund]')).toBeNull();
    const print = vi.spyOn(window, 'print').mockImplementation(() => undefined);
    element.querySelector('button')!.click();
    expect(print).toHaveBeenCalledOnce();
  });

  it('says when the money went back', async () => {
    const { element } = await show({ ...ORDER, status: 'CANCELLED', refundStatus: 'SUCCEEDED' });
    expect(element.querySelector('[data-testid=receipt-refund]')?.textContent).toContain('ยกเลิก');
  });

  it('does not call a returned order cancelled', async () => {
    const { element } = await show({
      ...ORDER,
      refundStatus: 'SUCCEEDED',
      returnRequest: {
        reason: 'Torn',
        refusal: null,
        decision: null,
        requestedAt: '2026-12-22T00:00:00Z',
        items: [{ variantId: 'v1', quantity: 1, restocked: 0 }],
        refundAmount: 112.5,
        pointsBack: 0,
        restockedAt: null,

        shipment: null,
      },
    });
    const refund = element.querySelector('[data-testid=receipt-refund]')?.textContent;
    expect(refund).toContain('คืนสินค้าแล้ว');
    expect(refund).toContain('฿112.50');
    expect(element.textContent).toContain('คืนแล้ว 1 ชิ้น');
  });

  it('gives no receipt for an order that nobody paid', async () => {
    const { element } = await show({ ...ORDER, status: 'PENDING_PAYMENT' });
    expect(element.querySelector('article')).toBeNull();
    expect(element.querySelector('button')).toBeNull();
    expect(element.textContent).toContain('ยังไม่ได้ชำระเงิน');
  });
});
