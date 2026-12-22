import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ManagedProduct, UserProfile } from '../../core/api/api.models';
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

  it('asks before blocking a user, but not before unblocking', async () => {
    const page = TestBed.createComponent(AdminUsersPageComponent).componentInstance;
    const user = { id: 'u1', username: 'somchai', blocked: false } as UserProfile;
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);

    await page.toggleBlock(user);
    http.expectNone('/api/v1/auth/csrf');

    const unblocking = page.toggleBlock({ ...user, blocked: true });
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/admin/users/u1/block');
    expect(request.request.body).toEqual({ blocked: false });
    request.flush({});
    await unblocking;
    expect(confirm).toHaveBeenCalledTimes(1);
    expect(page.busyId()).toBe('');
  });

  it('asks before deleting a product and starts a search on the first page', async () => {
    const page = TestBed.createComponent(AdminProductsPageComponent).componentInstance;
    const product = { id: 'p1', name: 'Mug', shopName: 'Shop' } as ManagedProduct;
    vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true);

    await page.remove(product);
    http.expectNone('/api/v1/auth/csrf');
    const removing = page.remove(product);
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne({ url: '/api/v1/admin/products/p1', method: 'DELETE' }).flush(null);
    await removing;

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
