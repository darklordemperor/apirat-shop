import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AdminCategoriesPageComponent } from './admin-categories.page';

const URL = '/api/v1/admin/categories';

describe('AdminCategoriesPageComponent', () => {
  let http: HttpTestingController;

  async function open() {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminCategoriesPageComponent);
    fixture.detectChanges();
    http.expectOne(URL).flush([
      { id: 'a', slug: 'toys', name: 'ของเล่น', products: 3 },
      { id: 'b', slug: 'pets', name: 'สัตว์เลี้ยง', products: 0 },
      { id: 'c', slug: 'books', name: 'หนังสือ', products: 9 },
    ]);
    await fixture.whenStable();
    return fixture;
  }

  /** Every write asks for the CSRF cookie first. */
  function expectWrite(method: string, url: string) {
    http.expectOne('/api/v1/auth/csrf').flush({});
    return http.expectOne({ method, url });
  }

  it('sends the whole order when one category moves', async () => {
    const page = (await open()).componentInstance;
    void page.move(2, 1);
    expect(expectWrite('PUT', `${URL}/order`).request.body).toEqual(['a', 'c', 'b']);
  });

  it('asks where the products go before deleting', async () => {
    const fixture = await open();
    const element: HTMLElement = fixture.nativeElement;
    const page = fixture.componentInstance;
    page.open('delete', page.categories.value()![0]);
    fixture.detectChanges();
    const targets = [...element.querySelectorAll('option')].map((option) => option.value);
    expect(targets).toEqual(['b', 'c']);
    element.querySelector<HTMLInputElement>('input[aria-label="เหตุผล"]')!.value = 'รวมหมวด';
    element.querySelector('app-reason-form form')!.dispatchEvent(new Event('submit'));
    expect(expectWrite('DELETE', `${URL}/a`).request.body).toEqual({
      moveProductsTo: 'b',
      reason: 'รวมหมวด',
    });
  });

  it('keeps what was typed when the slug is taken', async () => {
    const fixture = await open();
    const form = document.createElement('form');
    let resets = 0;
    form.reset = () => resets++;
    const saving = fixture.componentInstance.create(' Toys ', 'toys', form);
    const request = expectWrite('POST', URL);
    expect(request.request.body).toEqual({ slug: 'toys', name: 'Toys' });
    request.flush(
      { type: 'https://apirat.shop/problems/category-slug-taken' },
      { status: 409, statusText: 'Conflict' },
    );
    await saving;
    expect(fixture.componentInstance.error()).toContain('ชื่อในลิงก์');
    expect(resets).toBe(0);
  });
});
