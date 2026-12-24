import { vi } from 'vitest';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ShopSettingsPageComponent } from './shop-settings.page';

const SHOP = {
  id: 's1',
  name: 'Mugs',
  description: 'Handmade',
  shippingOptions: [
    { carrier: 'OTHER', baseFee: 40, upcountryExtra: 0, remoteExtra: 0, extraKgFee: 0 },
  ],
  mall: false,
  holiday: null,
};

describe('ShopSettingsPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ShopSettingsPageComponent>;

  async function show(shop: object, status = 200): Promise<ShopSettingsPageComponent> {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ShopSettingsPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/seller/shop').flush(shop, { status, statusText: 'x' });
    await fixture.whenStable();
    return fixture.componentInstance;
  }

  it('starts with the current text and saves the new one', async () => {
    const page = await show(SHOP);
    expect(page.form.getRawValue()).toEqual({ name: 'Mugs', description: 'Handmade' });

    page.form.patchValue({ name: '  ' });
    await page.save();
    http.expectNone('/api/v1/auth/csrf');

    page.form.patchValue({ name: 'Mugs & Co' });
    const saving = page.save();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: '/api/v1/seller/shop/profile' });
    expect(request.request.body).toEqual({ name: 'Mugs & Co', description: 'Handmade' });
    request.flush({ ...SHOP, name: 'Mugs & Co' });
    await saving;
    await fixture.whenStable();
    expect(page.notice()).not.toBe('');
    expect(page.form.getRawValue().name).toBe('Mugs & Co');
  });

  it('keeps the typed text when saving fails', async () => {
    const page = await show(SHOP);
    page.form.patchValue({ description: 'Long new text' });
    const saving = page.save();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http
      .expectOne('/api/v1/seller/shop/profile')
      .flush({}, { status: 403, statusText: 'Forbidden' });
    await saving;
    await fixture.whenStable();
    expect(page.error()).not.toBe('');
    expect(page.form.getRawValue().description).toBe('Long new text');
  });

  it('plans a holiday without losing what is being typed', async () => {
    const page = await show(SHOP);
    page.form.patchValue({ description: 'Half a sen' });
    const form: HTMLElement = fixture.nativeElement.querySelector('app-shop-holiday-form');
    const [from, until] = form.querySelectorAll('input');
    from.value = '2099-12-30';
    until.value = '2100-01-03';
    form.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: '/api/v1/seller/shop/holiday' });
    expect(request.request.body).toEqual({ closedFrom: '2099-12-30', opensOn: '2100-01-03' });
    request.flush({ ...SHOP, holiday: { ...request.request.body, closed: false } });
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(form.textContent).toContain('ยกเลิกวันหยุด');
    });
    expect(page.form.getRawValue().description).toBe('Half a sen');
  });

  it('locks the name of a Mall shop', async () => {
    await show({ ...SHOP, mall: true });
    expect(fixture.nativeElement.querySelector('input').readOnly).toBe(true);
    expect(fixture.nativeElement.querySelector('textarea').readOnly).toBe(false);
  });

  it('sends a seller without a shop to the application', async () => {
    await show({}, 404);
    expect(fixture.nativeElement.querySelector('a').getAttribute('href')).toBe('/sell');
  });
});
