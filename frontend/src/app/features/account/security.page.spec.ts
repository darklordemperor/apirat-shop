import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ShopRole } from '../../core/auth/auth.models';
import { AuthStore } from '../../core/auth/auth.store';
import { SecurityPageComponent } from './security.page';
import { TwoStepHintComponent } from './two-step-hint.component';

describe('SecurityPageComponent', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  async function show(authenticators: readonly object[], ...roles: ShopRole[]) {
    TestBed.inject(AuthStore).setSessionForTest({
      authenticated: true,
      user: { id: '1', username: 'somchai', email: null, displayName: 'Somchai', roles },
    });
    const fixture = TestBed.createComponent(SecurityPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/users/me/authenticators').flush(authenticators);
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    const press = (text: string) =>
      [...element.querySelectorAll('button')]
        .find((button) => button.textContent!.trim() === text)!
        .click();
    return { fixture, element, press };
  }

  const settle = () => new Promise((resolve) => setTimeout(resolve));

  it('goes to Keycloak to add or remove an authenticator', async () => {
    const auth = TestBed.inject(AuthStore);
    const add = vi.spyOn(auth, 'addAuthenticator').mockImplementation(() => undefined);
    const remove = vi.spyOn(auth, 'removeAuthenticator').mockImplementation(() => undefined);
    const { element, press } = await show(
      [
        { id: 'c1', label: null, addedAt: '2026-12-23T00:00:00Z', passkey: false },
        { id: 'c2', label: 'Laptop', addedAt: '2026-12-24T00:00:00Z', passkey: true },
      ],
      'CUSTOMER',
    );
    const passkeys = element.querySelector('[data-testid=passkeys]')!;
    expect(passkeys.querySelectorAll('li')).toHaveLength(1);
    expect(passkeys.textContent).toContain('Laptop');
    const addKey = vi.spyOn(auth, 'addPasskey').mockImplementation(() => undefined);
    press('เพิ่มพาสคีย์');
    expect(addKey).toHaveBeenCalledOnce();
    expect(element.querySelector('[data-testid=two-step-state]')!.textContent).toContain('เปิดอยู่');
    press('เพิ่มอีกเครื่อง');
    press('ลบ');
    expect(add).toHaveBeenCalledOnce();
    expect(remove).toHaveBeenCalledWith('c1');
  });

  it('collects the data of every service into one file', async () => {
    const { fixture } = await show([], 'CUSTOMER');
    let saved: Blob | undefined;
    vi.stubGlobal('URL', {
      ...URL,
      createObjectURL: (blob: Blob) => ((saved = blob), 'blob:x'),
      revokeObjectURL: () => undefined,
    });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockReturnValue();
    const downloading = fixture.componentInstance.download();
    for (const service of ['user', 'catalog', 'inventory', 'order', 'mock-payment']) {
      http.expectOne(`/api/v1/my-data/${service}-service`).flush({ from: service });
    }
    await downloading;
    vi.unstubAllGlobals();
    expect(click).toHaveBeenCalledOnce();
    expect(JSON.parse(await saved!.text())['order-service']).toEqual({ from: 'order' });
  });

  it('deletes the account of a customer who typed the name and gave up the money', async () => {
    const { fixture, element, press } = await show([], 'CUSTOMER');
    press('ลบบัญชีของฉัน');
    fixture.detectChanges();
    http.expectOne('/api/v1/wallet').flush({ balance: 20 });
    await fixture.whenStable();
    expect(element.textContent).toContain('฿20.00');
    const box = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    box.checked = true;
    box.dispatchEvent(new Event('change'));
    element.querySelector<HTMLInputElement>('app-delete-account .field-input')!.value = 'somchai';
    element.querySelector('app-delete-account form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    await settle();
    const request = http.expectOne('/api/v1/users/me/deletion');
    expect(request.request.body).toEqual({ username: 'somchai', giveUpBalance: true });
    request.flush(null);
    await settle();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne('/api/v1/auth/logout').flush(null);
    await fixture.whenStable();
    expect(element.textContent).toContain('ลบบัญชีและออกจากระบบแล้ว');
    expect(TestBed.inject(AuthStore).isAuthenticated()).toBe(false);
  });

  it('does not offer it to sellers', async () => {
    const { element } = await show([], 'CUSTOMER', 'SELLER');
    expect(element.querySelector('app-delete-account button')).toBeNull();
  });

  it('reminds only of a login without a second step', async () => {
    const app = { id: 'c1', label: null, addedAt: '', passkey: false };
    // The password works next to a passkey, but not without the code of an app
    for (const authenticators of [[], [{ ...app, passkey: true }], [app]]) {
      const fixture = TestBed.createComponent(TwoStepHintComponent);
      fixture.detectChanges();
      http.expectOne('/api/v1/users/me/authenticators').flush(authenticators);
      await fixture.whenStable();
      expect(fixture.nativeElement.querySelector('a') !== null).toBe(!authenticators.includes(app));
    }
  });
});
