import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { LowStockSettingComponent } from './low-stock-setting.component';

const URL = '/api/v1/seller/inventory/low-stock/p1';

describe('LowStockSettingComponent', () => {
  let fixture: ComponentFixture<LowStockSettingComponent>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(LowStockSettingComponent);
    fixture.componentRef.setInput('productId', 'p1');
    fixture.detectChanges();
  });

  const find = <T extends HTMLElement>(selector: string): T =>
    fixture.nativeElement.querySelector(selector) as T;

  it('saves the number of units, or that the shop wants no news', async () => {
    http.expectOne(URL).flush({ units: 5 });
    await fixture.whenStable();
    const units = find<HTMLInputElement>('input[type=number]');
    expect(units.value).toBe('5');
    units.value = '12';
    find('form').dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const first = http.expectOne(URL);
    expect(first.request.method).toBe('PUT');
    expect(first.request.body).toEqual({ units: 12 });
    first.flush(null);
    await vi.waitFor(() => expect(find('[role=status]')).not.toBeNull());

    find('input[type=checkbox]').click();
    await fixture.whenStable();
    expect(units.disabled).toBe(true);
    find('form').dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    expect(http.expectOne(URL).request.body).toEqual({ units: null });
  });
});
