import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SavedAddress } from '../../core/api/api.models';
import { AddressesPageComponent } from './addresses.page';

const HOME: SavedAddress = {
  id: 'a1',
  recipientName: 'สมชาย',
  phone: '0812345678',
  address: '1 ถนนหลัก',
  postalCode: '10110',
  isDefault: true,
};

describe('AddressesPageComponent', () => {
  it('changes an address, and keeps the form open when that fails', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AddressesPageComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    http.expectOne('/api/v1/users/me/addresses').flush([HOME]);
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('+66 81 234 5678');

    page.edit(HOME);
    page.form.patchValue({ phone: '081' });
    await page.save();
    http.expectNone('/api/v1/auth/csrf');

    page.form.patchValue({ phone: '021234567' });
    const answer = async (status: number) => {
      const saving = page.save();
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne({ url: '/api/v1/users/me/addresses/a1', method: 'PUT' });
      expect(request.request.body).toEqual({
        recipientName: 'สมชาย',
        phone: '021234567',
        address: '1 ถนนหลัก',
        postalCode: '10110',
      });
      request.flush({}, { status, statusText: 'Status' });
      await saving;
    };
    await answer(503);
    expect(page.editing()).toBe(HOME);
    expect(page.error()).not.toBe('');
    await answer(200);
    expect(page.editing()).toBeUndefined();
    expect(page.error()).toBe('');
  });
});
