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
      { id: 'a', slug: 'toys', name: 'ของเล่น', parentId: null, products: 3 },
      { id: 'b', slug: 'pets', name: 'สัตว์เลี้ยง', parentId: null, products: 0 },
      { id: 'b1', slug: 'cats', name: 'แมว', parentId: 'b', products: 2 },
      { id: 'b2', slug: 'dogs', name: 'สุนัข', parentId: 'b', products: 1 },
      { id: 'c', slug: 'books', name: 'หนังสือ', parentId: null, products: 9 },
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
    const byId = (id: string) => page.categories.value()!.find((category) => category.id === id)!;
    // Past the whole main category before it, whatever is below that one
    void page.swap(byId('c'), -1);
    expect(expectWrite('PUT', `${URL}/order`).request.body).toEqual(['a', 'c', 'b1', 'b2', 'b']);
    void page.swap(byId('b1'), 1);
    expect(expectWrite('PUT', `${URL}/order`).request.body).toEqual(['a', 'b', 'b2', 'b1', 'c']);
  });

  it('moves a category below another one, but not one with others below it', async () => {
    const fixture = await open();
    const rows = [
      ...fixture.nativeElement.querySelectorAll('[data-testid="category"]'),
    ] as HTMLElement[];
    const buttons = (row: HTMLElement) =>
      [...row.querySelectorAll('button')].map((button) => button.textContent.trim());
    expect(buttons(rows[0])).toEqual(['↑', '↓', 'เปลี่ยนชื่อ', 'ย้าย', 'ลบ']);
    expect(buttons(rows[1])).toEqual(['↑', '↓', 'เปลี่ยนชื่อ']);

    [...rows[2].querySelectorAll('button')].find((b) => b.textContent.includes('ย้าย'))!.click();
    fixture.detectChanges();
    const select = rows[2].querySelector('select')!;
    expect(select.value).toBe('b');
    select.value = '';
    select.form!.dispatchEvent(new Event('submit'));
    expect(expectWrite('PUT', `${URL}/b1/parent`).request.body).toEqual({ parentId: null });
  });

  it('asks where the products go before deleting', async () => {
    const fixture = await open();
    const element: HTMLElement = fixture.nativeElement;
    const page = fixture.componentInstance;
    page.open('delete', page.categories.value()![0]);
    fixture.detectChanges();
    const targets = [...element.querySelectorAll('li option')].map((option) =>
      option.textContent.trim(),
    );
    expect(targets).toEqual(['สัตว์เลี้ยง', 'สัตว์เลี้ยง › แมว', 'สัตว์เลี้ยง › สุนัข', 'หนังสือ']);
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
    const saving = fixture.componentInstance.create(' Toys ', 'toys', 'b', form);
    const request = expectWrite('POST', URL);
    expect(request.request.body).toEqual({ slug: 'toys', name: 'Toys', parentId: 'b' });
    request.flush(
      { type: 'https://apirat.shop/problems/category-slug-taken' },
      { status: 409, statusText: 'Conflict' },
    );
    await saving;
    expect(fixture.componentInstance.error()).toContain('ชื่อในลิงก์');
    expect(resets).toBe(0);
  });
});
