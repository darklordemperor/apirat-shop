import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { AuthStore } from '../../core/auth/auth.store';
import { NotificationBellComponent } from '../../shared/ui/notification-bell.component';
import { NotificationsPageComponent } from './notifications.page';

describe('notifications', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(AuthStore).setSessionForTest({
      authenticated: true,
      user: { id: 'u1', username: 'c', displayName: 'C', email: null, roles: ['CUSTOMER'] },
    });
  });

  it('tells what happened, then marks only what was shown as read', async () => {
    const bell = TestBed.createComponent(NotificationBellComponent);
    const fixture = TestBed.createComponent(NotificationsPageComponent);
    bell.detectChanges();
    fixture.detectChanges();
    http.expectOne('/api/v1/notifications/unread-count').flush({ unread: 1 });
    http
      .expectOne('/api/v1/users/me/message-settings')
      .flush({ orderEmails: true, language: 'th' });
    const news = { orderId: 'o1', shopName: 'Shop', productName: 'Mug', otherProducts: 0 };
    http.expectOne('/api/v1/notifications?page=0').flush({
      items: [
        { ...news, id: '1', kind: 'ORDER_SHIPPED', createdAt: '2026-12-02T00:00:00Z', read: false },
        {
          ...news,
          id: '2',
          kind: 'SALE_NEW',
          otherProducts: 2,
          createdAt: '2026-12-01T00:00:00Z',
          read: true,
        },
        {
          ...news,
          id: '3',
          kind: 'WISH_PRICE_DROPPED',
          orderId: null,
          productSlug: 'mug-1',
          price: 99.5,
          createdAt: '2026-11-30T00:00:00Z',
          read: true,
        },
      ],
      page: 0,
      size: 20,
      totalItems: 3,
      totalPages: 1,
    });
    await vi.waitFor(() => http.expectOne('/api/v1/auth/csrf').flush({}));
    const read = await vi.waitFor(() => http.expectOne('/api/v1/notifications/read'));
    expect(read.request.body).toEqual({ until: '2026-12-02T00:00:00Z' });
    expect(bell.nativeElement.querySelector('a').getAttribute('aria-label')).toContain('1');

    read.flush(null);
    await vi.waitFor(() =>
      http.expectOne('/api/v1/notifications/unread-count').flush({ unread: 0 }),
    );
    await bell.whenStable();
    expect(bell.nativeElement.querySelector('[data-testid="unread-badge"]')).toBeNull();

    const links = [...fixture.nativeElement.querySelectorAll('li a')];
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/orders',
      '/seller/orders',
      '/products/mug-1',
    ]);
    expect(links[0].textContent).toContain('ใหม่');
    expect(links[1].textContent).toContain('Mug และอีก 2 รายการ');
    expect(links[2].textContent).toContain('฿99.50');
  });
});
