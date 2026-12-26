import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { ManagedProduct, SellerOrder, NewShipment, StockItem } from '../../core/api/api.models';
import { ShopRole, StaffMembership } from '../../core/auth/auth.models';
import { AuthStore } from '../../core/auth/auth.store';
import { ApplySellerPageComponent } from './apply-seller.page';
import { ProductStockPageComponent } from './product-stock.page';
import { SellerDashboardPageComponent } from './seller-dashboard.page';
import { ShippingSettingsPageComponent } from './shipping-settings.page';
import { ShopStaffPageComponent } from './shop-staff.page';
import { SellerOrdersPageComponent } from './seller-orders.page';
import { ShipmentFormComponent } from './shipment-form.component';

describe('seller pages', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: 'p1' }) } },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    signIn(['CUSTOMER', 'SELLER']);
  });

  function signIn(roles: ShopRole[], membership: StaffMembership | null = null): void {
    const user = { id: 'u', username: 'u', email: null, displayName: 'U', roles };
    TestBed.inject(AuthStore).setSessionForTest({ authenticated: true, user }, membership);
  }

  it('shows staff only the part of the shop they take care of', async () => {
    signIn(['CUSTOMER'], {
      id: 'm1',
      shopName: 'Mugs',
      ownerName: 'Nicha',
      permissions: ['ORDERS'],
      accepted: true,
    });
    const fixture = TestBed.createComponent(SellerDashboardPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/seller/shop').flush({ id: 's1', name: 'Mugs', shippingOptions: [] });
    http.expectOne('/api/v1/users/me/authenticators').flush([]);
    await fixture.whenStable();
    const text = fixture.nativeElement.textContent;
    expect(text).toContain('คุณเป็นพนักงานของร้านนี้');
    expect(text).toContain('คำสั่งซื้อของร้าน');
    expect(text).not.toContain('สินค้าของฉัน');
    expect(text).not.toContain('ตั้งค่าการจัดส่ง');
    http.verify();
  });

  it('invites staff only with a name and a permission', async () => {
    const page = TestBed.createComponent(ShopStaffPageComponent).componentInstance;
    page.username.set(' helper ');
    await page.invite();
    expect(page.error()).toContain('สิทธิ์');
    page.permissions.set(['CHAT']);
    const sending = page.invite();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'POST', url: '/api/v1/seller/staff' });
    expect(request.request.body).toEqual({ username: 'helper', permissions: ['CHAT'] });
    request.flush(null);
    await sending;
    expect(page.notice()).toContain('helper');
    expect(page.permissions()).toEqual([]);
  });

  it('sends an application only when the form is complete', async () => {
    const page = TestBed.createComponent(ApplySellerPageComponent).componentInstance;
    const form = {
      shopName: 'Shop',
      description: 'Mugs',
      phone: 'not a number',
      pickupAddress: 'Bangkok',
    };
    page.form.setValue(form);
    await page.submit();
    http.expectNone('/api/v1/auth/csrf');
    expect(page.error()).not.toBe('');

    page.form.patchValue({ phone: '0812345678' });
    const sending = page.submit();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/seller-applications');
    expect(request.request.body).toEqual({ ...form, phone: '0812345678' });
    request.flush({});
    await sending;
    expect(page.error()).toBe('');
  });

  it('shows how to open a shop when the seller has none', async () => {
    const fixture = TestBed.createComponent(SellerDashboardPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/seller/shop').flush({}, { status: 404, statusText: 'Not Found' });
    http.expectOne('/api/v1/users/me/authenticators').flush([]);
    http
      .expectOne((request) => request.url === '/api/v1/seller/products')
      .flush({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 });
    await fixture.whenStable();

    expect(fixture.nativeElement.textContent).toContain('บัญชีนี้ยังไม่มีร้านค้า');
    expect(fixture.nativeElement.textContent).not.toContain('+ เพิ่มสินค้า');
  });

  it('shows what is left of each product and searches from the first page', async () => {
    const fixture = TestBed.createComponent(SellerDashboardPageComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    const item = (id: string) => ({ id, name: id, imageUrl: null, minPrice: 1, maxPrice: 1 });
    http.expectOne('/api/v1/users/me/authenticators').flush([]);
    // Without a shop there are no panels above the products, which these would wait for
    http.expectOne('/api/v1/seller/shop').flush({}, { status: 404, statusText: 'Not Found' });
    http
      .expectOne((request) => request.url === '/api/v1/seller/products')
      .flush({ items: [item('p1'), item('p2')], page: 0, size: 20, totalItems: 2, totalPages: 1 });
    await vi.waitFor(() =>
      http
        .expectOne((request) => request.url === '/api/v1/seller/inventory/totals')
        .flush([{ productId: 'p1', available: 1200 }]),
    );
    await vi.waitFor(() =>
      expect(fixture.nativeElement.querySelector('li').textContent).toContain('เหลือ 1,200 ชิ้น'),
    );
    expect(fixture.nativeElement.textContent.match(/สินค้าหมด/g)).toHaveLength(1);

    page.page.set(2);
    page.search('  mug ');
    expect([page.query(), page.page()]).toEqual(['mug', 0]);
  });

  it('saves the ways to send together with the amount for free shipping', async () => {
    const page = TestBed.createComponent(ShippingSettingsPageComponent).componentInstance;
    const post = { baseFee: 40, upcountryExtra: 10, remoteExtra: 50, extraKgFee: 15 };
    page.options.set([{ carrier: 'THAILAND_POST', ...post }]);
    page.add();
    page.edit(1, { baseFee: 60 });
    page.makeUsual(1);
    const [usual, other] = page.options();
    expect(usual).toEqual({ ...post, carrier: 'FLASH_EXPRESS', baseFee: 60 });
    expect(other.carrier).toBe('THAILAND_POST');
    expect(page.unused()).not.toContain('FLASH_EXPRESS');
    for (const [amount, sent] of [
      [500, 500],
      [NaN, null],
    ]) {
      const saving = page.save(amount!);
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne({ method: 'PATCH', url: '/api/v1/seller/shop' });
      expect(request.request.body).toEqual({
        shippingOptions: [usual, other],
        freeShippingFrom: sent,
      });
      request.flush({ shippingOptions: [usual, other], freeShippingFrom: sent });
      await saving;
    }
  });

  it('hides a product and shows it again', async () => {
    const page = TestBed.createComponent(SellerDashboardPageComponent).componentInstance;
    for (const hidden of [true, false]) {
      const saving = page.setHidden({ id: 'p1' } as ManagedProduct, hidden);
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne('/api/v1/seller/products/p1/hidden');
      expect(request.request.body).toEqual({ hidden, publishAt: null });
      request.flush(null);
      await saving;
      expect(page.notice()).toContain(hidden ? 'ซ่อนสินค้าแล้ว' : 'แสดงสินค้าแล้ว');
    }
  });

  it('sends the stock that the seller saw, so a change in between is not overwritten', async () => {
    const page = TestBed.createComponent(ProductStockPageComponent).componentInstance;
    const item = { variantId: 'v1', onHand: 5, reserved: 1, available: 4 } as StockItem;

    const saving = page.save(item, 9);
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne(
      (candidate) => candidate.url.includes('v1') && candidate.method !== 'GET',
    );
    expect(Object.values(request.request.body)).toEqual(expect.arrayContaining([9, 5]));
    request.flush({}, { status: 409, statusText: 'Conflict' });
    await saving;

    expect(page.notice()).toBe('');
    expect(page.error()).not.toBe('');
  });

  it('asks for a tracking number unless the shop delivers itself', () => {
    const fixture = TestBed.createComponent(ShipmentFormComponent);
    const sent: NewShipment[] = [];
    fixture.componentInstance.confirmed.subscribe((shipment) => sent.push(shipment));
    fixture.detectChanges();
    const form = (fixture.nativeElement as HTMLElement).querySelector('form')!;
    const input = form.querySelector('input')!;
    expect(form.checkValidity()).toBe(false);
    input.value = 'TH0123456789-A';
    input.dispatchEvent(new Event('input'));
    expect(form.checkValidity()).toBe(true);
    form.dispatchEvent(new Event('submit'));

    fixture.componentInstance.carrier.set('SHOP');
    fixture.detectChanges();
    expect(form.querySelector('input')).toBeNull();
    form.dispatchEvent(new Event('submit'));
    expect(sent).toEqual([
      { carrier: 'THAILAND_POST', trackingNumber: 'TH0123456789-A' },
      { carrier: 'SHOP', trackingNumber: null },
    ]);
  });

  it('starts on the first page of another status and reports a failed shipment', async () => {
    const page = TestBed.createComponent(SellerOrdersPageComponent).componentInstance;
    page.page.set(2);
    page.filter('SHIPPED');
    expect([page.status(), page.page()]).toEqual(['SHIPPED', 0]);

    // A number is looked up in every state; without one the open orders are back
    page.page.set(1);
    page.search('#a1b2 ');
    expect([page.number(), page.status(), page.page()]).toEqual(['a1b2', '', 0]);
    page.search('');
    expect([page.number(), page.status()]).toEqual(['', 'PAID']);

    const shipment = { carrier: 'KEX', trackingNumber: 'KEX000111' } as const;
    const shipping = page.ship({ order: { id: 'o1' } } as SellerOrder, shipment);
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/seller/orders/o1/ship');
    expect(request.request.body).toEqual(shipment);
    request.flush({}, { status: 409, statusText: 'Conflict' });
    await shipping;
    expect(page.error()).not.toBe('');
    expect(page.busy()).toBe(false);
  });

  it('puts only units that came back on sale again', async () => {
    const page = TestBed.createComponent(SellerOrdersPageComponent).componentInstance;
    const row = {
      order: {
        id: 'o1',
        refundStatus: 'SUCCEEDED',
        returnRequest: { items: [{ variantId: 'v1', quantity: 2, restocked: 1 }] },
        items: [
          { variantId: 'v1', quantity: 3 },
          { variantId: 'v2', quantity: 1 },
        ],
      },
    } as unknown as SellerOrder;
    expect(page.returnedItems(row).map((item) => [item.variantId, item.quantity])).toEqual([
      ['v1', 2],
    ]);
    expect(page.restocked(row)).toBe(1);
    page.startRestocking(row);
    expect(page.units()).toEqual([{ variantId: 'v1', quantity: 2 }]);
    page.units.set([{ variantId: 'v1', quantity: 1 }]);
    const restocking = page.restock(row);
    http.expectOne('/api/v1/auth/csrf').flush({});
    await new Promise((resolve) => setTimeout(resolve));
    const request = http.expectOne('/api/v1/seller/orders/o1/return/restock');
    expect(request.request.body).toEqual({ items: [{ variantId: 'v1', quantity: 1 }] });
    request.flush({});
    await restocking;
    expect(page.restockingId()).toBe('');
  });
});
