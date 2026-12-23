import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { provideRouter, TitleStrategy } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { App } from './app';
import { ShopRole } from './core/auth/auth.models';
import { routes } from './app.routes';
import { PageTitleStrategy } from './core/routing/page-title.strategy';

describe('App Shell', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter(routes),
        { provide: TitleStrategy, useExisting: PageTitleStrategy },
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }).compileComponents();
  });

  it('renders customer top header and iOS safe-area mobile bottom navigation', () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    const compiled = fixture.nativeElement as HTMLElement;

    expect(compiled.querySelector('[data-testid="top-header"]')).not.toBeNull();
    expect(compiled.querySelector('[data-testid="mobile-bottom-nav"]')).not.toBeNull();
    expect(compiled.textContent).toContain('Apirat Shop');
  });

  it('links to the same page in English before the router has opened it', () => {
    TestBed.inject(Location).go('/orders?status=PAID');
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    const link: HTMLElement = fixture.nativeElement.querySelector('a[hreflang="en"]');
    expect(link.getAttribute('href')).toBe('/en/orders?status=PAID&lang=en');
  });

  it('says that an unknown page does not exist, and gives other pages their title back', async () => {
    const harness = await RouterTestingHarness.create('/no-such-page');
    expect(harness.routeNativeElement?.textContent).toContain('ไม่พบหน้านี้');
    expect(TestBed.inject(Title).getTitle()).toBe('ไม่พบหน้านี้ — Apirat Shop');

    await harness.navigateByUrl('/');
    expect(TestBed.inject(Title).getTitle()).toBe('Apirat Shop — ช้อปหลายร้านในที่เดียว');
  });

  it.each<[ShopRole[] | null, string[]]>([
    [null, ['/', '/cart', '/orders', '/sell']],
    [['CUSTOMER'], ['/', '/cart', '/orders', '/sell']],
    [
      ['CUSTOMER', 'SELLER'],
      ['/', '/cart', '/orders', '/seller'],
    ],
    [['ADMIN'], ['/', '/admin']],
  ])('gives %j only bottom links that work, and no logout there', async (roles, paths) => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();
    const user = { id: '1', username: 'u', email: 'u@example.com', displayName: 'U', roles };
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/auth/session')
      .flush({ authenticated: roles !== null, user: roles && user });

    const nav: HTMLElement = fixture.nativeElement.querySelector(
      '[data-testid="mobile-bottom-nav"]',
    );
    await vi.waitFor(() => {
      const links = [...nav.querySelectorAll('a')];
      expect(links.map((link) => link.getAttribute('href'))).toEqual(paths);
    });
    expect(nav.querySelector('button')).toBeNull();
  });
});
