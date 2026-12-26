import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Carrier } from '../../core/api/api.models';
import { ShipOrdersPageComponent } from './ship-orders.page';

const toShip = (id: string, carrier: Carrier | null, shipsOn: string | null = null) => ({
  order: {
    id: `${id}-0000`,
    shopName: 'Shop',
    status: 'PAID',
    delivery: carrier && { carrier, weightGrams: 100, shipsOn },
    items: [{ productName: 'Mug', optionLabel: 'Blue', quantity: 2 }],
  },
  shipTo: { recipientName: `Buyer ${id}`, phone: '0812345678', address: 'Bangkok 10110' },
  deadline: null,
});

describe('ShipOrdersPageComponent', () => {
  it('prints what goes into the parcel, for a gift without prices', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const print = vi.spyOn(window, 'print').mockReturnValue();
    const fixture = TestBed.createComponent(ShipOrdersPageComponent);
    fixture.detectChanges();
    const plain = toShip('aaaaaaaa', 'KEX');
    const items = [{ ...plain.order.items[0], unitPrice: 50, discount: 10 }];
    const priced = { ...plain, order: { ...plain.order, items, total: 130 } };
    const gift = { message: 'Happy birthday', hidePrices: true };
    const unpaid = {
      ...priced,
      order: { ...priced.order, id: 'cccccccc-0000', cash: { collectedAt: null } },
    };
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/seller/orders/to-ship')
      .flush({ items: [priced, { ...priced, gift }, unpaid], totalItems: 3 });
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    const [paid, outside, collect] = page.querySelectorAll('[data-testid="label"]');
    expect(outside.textContent).not.toContain('Mug');
    expect(paid.textContent).not.toContain('฿');
    expect(collect.textContent).toContain('เก็บเงินปลายทาง ฿130.00');

    fixture.componentInstance.print('SLIPS');
    await fixture.whenStable();
    expect(print).toHaveBeenCalledOnce();
    const [bought, given] = page.querySelectorAll('[data-testid="slip"]');
    expect(bought.textContent).toContain('฿90.00');
    expect(bought.textContent).toContain('฿130.00');
    expect(given.textContent).toContain('Happy birthday');
    expect(given.textContent).toContain('Mug');
    expect(given.textContent).not.toContain('฿');
    print.mockRestore();
  });

  it('fills in pasted numbers, sends what is chosen and keeps what failed', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ShipOrdersPageComponent);
    fixture.detectChanges();
    const rows = [
      toShip('aaaaaaaa', 'KEX'),
      toShip('bbbbbbbb', 'KEX', '2999-01-01'),
      toShip('cccccccc', 'SHOP'),
      toShip('dddddddd', null),
    ];
    http.expectOne('/api/v1/seller/orders/to-ship').flush({ items: rows, totalItems: 60 });
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    // Not the pre-order
    const labels = [...page.querySelectorAll('[data-testid="label"]')];
    expect(labels.map((label) => label.querySelector('.font-mono')!.textContent)).toEqual([
      'AAAAAAAA',
      'CCCCCCCC',
      'DDDDDDDD',
    ]);
    expect(labels[0].textContent).toContain('Mug Blue × 2');
    expect(page.textContent).toContain('ยังมีอีก 56 รายการ');

    const component = fixture.componentInstance;
    component.useCarrier('SPX');
    const paste = new Event('paste', { cancelable: true });
    Object.assign(paste, { clipboardData: { getData: () => 'TH0001\r\nTH0002\n' } });
    page.querySelector('[data-tracking]')!.dispatchEvent(paste);
    expect(paste.defaultPrevented).toBe(true);

    const shipping = component.ship();
    for (const [id, carrier, trackingNumber, status] of [
      ['aaaaaaaa', 'KEX', 'TH0001', 409],
      ['cccccccc', 'SHOP', null, 200],
      ['dddddddd', 'SPX', 'TH0002', 200],
    ] as const) {
      await vi.waitFor(() => http.expectOne('/api/v1/auth/csrf').flush({}));
      const request = await vi.waitFor(() =>
        http.expectOne(`/api/v1/seller/orders/${id}-0000/ship`),
      );
      expect(request.request.body).toEqual({ carrier, trackingNumber });
      request.flush({}, { status, statusText: 'x' });
    }
    await shipping;
    expect(component.notice()).toContain('2');
    await vi.waitFor(() =>
      http
        .expectOne('/api/v1/seller/orders/to-ship')
        .flush({ items: [rows[0], rows[1]], totalItems: 2 }),
    );
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelectorAll('[data-testid="parcel"]')).toHaveLength(2);
    });
    expect(page.querySelector('[role="alert"]')).not.toBeNull();
    expect(page.querySelector<HTMLInputElement>('[data-tracking]')!.value).toBe('TH0001');
  });
});
