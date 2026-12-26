import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthStore } from '../../core/auth/auth.store';
import { AdminDashboardPageComponent } from './admin-dashboard.page';

describe('AdminDashboardPageComponent', () => {
  async function open(authenticators: object[], confirmedUntil: string): Promise<HTMLElement> {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(AuthStore).setSessionForTest({
      authenticated: true,
      user: {
        id: 'a',
        username: 'admin1',
        email: null,
        displayName: 'Admin',
        roles: ['ADMIN'],
        confirmedUntil,
      },
    });
    const fixture = TestBed.createComponent(AdminDashboardPageComponent);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/users/me/authenticators')
      .flush(authenticators);
    await fixture.whenStable();
    return fixture.nativeElement;
  }
  const minutesFromNow = (minutes: number) => new Date(Date.now() + minutes * 60_000).toISOString();

  it('shows no page before there is an authenticator app; a passkey is not enough', async () => {
    const element = await open([{ id: '1', passkey: true }], minutesFromNow(5));
    expect(element.querySelector('router-outlet')).toBeNull();
    expect(element.querySelector('[data-testid=second-factor-required] a')).not.toBeNull();
  });

  it('asks for a new login when the last one is too old for changes', async () => {
    const element = await open([{ id: '1', passkey: false }], minutesFromNow(-1));
    expect(element.querySelector('router-outlet')).not.toBeNull();
    const confirm = vi.spyOn(TestBed.inject(AuthStore), 'confirmLogin').mockReturnValue();
    element.querySelector<HTMLButtonElement>('[data-testid=login-too-old] button')!.click();
    expect(confirm).toHaveBeenCalledWith('/');
  });

  it('says nothing after a recent login', async () => {
    const element = await open([{ id: '1', passkey: false }], minutesFromNow(5));
    expect(element.querySelector('router-outlet')).not.toBeNull();
    expect(element.querySelector('[data-testid=login-too-old]')).toBeNull();
  });
});
