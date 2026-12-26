import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ManagedProduct } from '../../core/api/api.models';
import { AdminApplicationsPageComponent } from './admin-applications.page';
import { AdminProductsPageComponent } from './admin-products.page';
import { AdminUsersPageComponent } from './admin-users.page';

describe('admin moderation pages', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => vi.restoreAllMocks());

  it('asks for a reason before blocking a user, but not before unblocking', async () => {
    const fixture = TestBed.createComponent(AdminUsersPageComponent);
    const root: HTMLElement = fixture.nativeElement;
    const user = { id: 'u1', username: 'somchai', displayName: 'Somchai', blocked: false };
    const list = async (blocked: boolean) => {
      fixture.detectChanges();
      http
        .expectOne((request) => request.url === '/api/v1/admin/users')
        .flush({
          items: [{ ...user, blocked }],
          page: 0,
          size: 20,
          totalItems: 1,
          totalPages: 1,
        });
      await fixture.whenStable();
    };
    const press = async (label: string) => {
      const buttons = [...root.querySelectorAll('button')];
      buttons.find((button) => button.textContent?.trim() === label)!.click();
      await fixture.whenStable();
    };
    const answer = async () => {
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne('/api/v1/admin/users/u1/block');
      request.flush({});
      await vi.waitFor(() => expect(fixture.componentInstance.busyId()).toBe(''));
      return request.request.body;
    };

    await list(false);
    await press('ระงับผู้ใช้');
    const reason = root.querySelector<HTMLInputElement>('app-reason-form input')!;
    const form = root.querySelector<HTMLFormElement>('app-reason-form form')!;
    reason.value = '  ';
    form.dispatchEvent(new Event('submit', { cancelable: true }));
    http.expectNone('/api/v1/auth/csrf');
    reason.value = ' Sold fakes ';
    form.dispatchEvent(new Event('submit', { cancelable: true }));
    expect(await answer()).toEqual({ blocked: true, reason: 'Sold fakes' });

    await list(true);
    expect(root.querySelector('app-reason-form')).toBeNull();
    await press('ยกเลิกระงับ');
    expect(await answer()).toEqual({ blocked: false, reason: undefined });
  });

  it('finds users by text and state, always from the first page', async () => {
    const fixture = TestBed.createComponent(AdminUsersPageComponent);
    const users = () => http.expectOne((request) => request.url === '/api/v1/admin/users');
    const found = { items: [], page: 0, size: 20, totalItems: 45, totalPages: 3 };
    fixture.detectChanges();
    users().flush(found);
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('พบ 45 บัญชี');
    expect(fixture.nativeElement.textContent).toContain('1 / 3');

    fixture.componentInstance.page.set(2);
    fixture.componentInstance.search(' som ');
    fixture.componentInstance.filter('true');
    fixture.detectChanges();
    const { params } = users().request;
    expect([params.get('q'), params.get('blocked'), params.get('page')]).toEqual([
      'som',
      'true',
      '0',
    ]);
  });

  it('deletes or blocks a product with the reason, and starts a search on the first page', async () => {
    const page = TestBed.createComponent(AdminProductsPageComponent).componentInstance;
    const product = { id: 'p1', name: 'Mug', shopName: 'Shop' } as ManagedProduct;
    page.ask(product, 'delete');
    http.expectNone('/api/v1/auth/csrf');
    const removing = page.confirmed(product, 'Fake brand');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const removal = http.expectOne({ url: '/api/v1/admin/products/p1', method: 'DELETE' });
    expect(removal.request.body).toEqual({ reason: 'Fake brand' });
    removal.flush(null);
    await removing;
    expect(page.asking()).toBeNull();

    // A refused request keeps the form open
    page.ask(product, 'block');
    const blocking = page.confirmed(product, 'Under review');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const block = http.expectOne('/api/v1/admin/products/p1/block');
    expect(block.request.body).toEqual({ blocked: true, reason: 'Under review' });
    block.flush({}, { status: 503, statusText: 'Unavailable' });
    await blocking;
    expect(page.asking()).not.toBeNull();

    page.page.set(3);
    page.search('  mug ');
    expect([page.query(), page.page()]).toEqual(['mug', 0]);
  });

  it('keeps the reason form open when a rejection fails', async () => {
    const page = TestBed.createComponent(AdminApplicationsPageComponent).componentInstance;
    page.rejectingId.set('a1');

    const failing = page.reject('a1', 'Incomplete');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/admin/seller-applications/a1/reject');
    expect(request.request.body).toEqual({ reason: 'Incomplete' });
    request.flush({}, { status: 409, statusText: 'Conflict' });
    await failing;

    expect(page.rejectingId()).toBe('a1');
    expect(page.error()).not.toBe('');
    expect(page.busy()).toBe(false);
  });
});
