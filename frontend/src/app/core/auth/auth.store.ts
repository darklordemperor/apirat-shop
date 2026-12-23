import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, PLATFORM_ID, signal } from '@angular/core';
import { catchError, firstValueFrom, of, switchMap, tap } from 'rxjs';
import { AuthSessionResponse, ShopRole } from './auth.models';

const ANONYMOUS_SESSION: AuthSessionResponse = {
  authenticated: false,
  user: null,
};

@Injectable({ providedIn: 'root' })
export class AuthStore {
  private readonly http = inject(HttpClient);
  private readonly platformId = inject(PLATFORM_ID);
  private readonly document = inject(DOCUMENT);

  private readonly sessionState = signal<AuthSessionResponse>(ANONYMOUS_SESSION);
  private readonly loadingState = signal<boolean>(false);
  private readonly initializedState = signal<boolean>(false);

  readonly session = this.sessionState.asReadonly();
  readonly loading = this.loadingState.asReadonly();
  readonly initialized = this.initializedState.asReadonly();

  readonly isAuthenticated = computed(() => this.sessionState().authenticated);
  readonly currentUser = computed(() => this.sessionState().user);
  readonly roles = computed<readonly ShopRole[]>(() => this.sessionState().user?.roles ?? []);
  readonly isCustomer = computed(() => this.roles().includes('CUSTOMER'));
  readonly isSeller = computed(() => this.roles().includes('SELLER'));
  readonly isAdmin = computed(() => this.roles().includes('ADMIN'));

  hasRole(role: ShopRole): boolean {
    return this.roles().includes(role);
  }

  async ensureLoaded(): Promise<AuthSessionResponse> {
    if (this.initializedState()) {
      return this.sessionState();
    }
    return this.refreshSession();
  }

  async refreshSession(): Promise<AuthSessionResponse> {
    if (!isPlatformBrowser(this.platformId)) {
      this.initializedState.set(true);
      return this.sessionState();
    }

    this.loadingState.set(true);
    try {
      const response = await firstValueFrom(
        this.http
          .get<AuthSessionResponse>('/api/v1/auth/session')
          .pipe(catchError(() => of(ANONYMOUS_SESSION))),
      );
      this.sessionState.set(response);
      this.initializedState.set(true);
      if (response.authenticated) {
        this.provisionProfile();
      }
      return response;
    } finally {
      this.loadingState.set(false);
    }
  }

  /** user-service creates the account row on first contact; without this, admins cannot see the user. */
  private provisionProfile(): void {
    this.http
      .get('/api/v1/users/me')
      .pipe(catchError(() => of(null)))
      .subscribe();
  }

  setSessionForTest(session: AuthSessionResponse): void {
    this.sessionState.set(session);
    this.initializedState.set(true);
  }

  loginWithKeycloak(): void {
    if (isPlatformBrowser(this.platformId)) {
      this.document.location.assign('/oauth2/authorization/keycloak');
    }
  }

  /** Keycloak asks for the password again, shows a code to scan, and sends the user back to /security. */
  addAuthenticator(): void {
    this.document.location.assign('/oauth2/authorization/keycloak?action=add-authenticator');
  }

  removeAuthenticator(id: string): void {
    this.document.location.assign(
      `/oauth2/authorization/keycloak?action=remove-authenticator&credential=${id}`,
    );
  }

  async logout(): Promise<void> {
    if (!isPlatformBrowser(this.platformId)) {
      return;
    }
    await firstValueFrom(
      this.http.get('/api/v1/auth/csrf').pipe(
        switchMap(() => this.http.post('/api/v1/auth/logout', {})),
        tap(() => this.sessionState.set(ANONYMOUS_SESSION)),
        catchError(() => {
          this.sessionState.set(ANONYMOUS_SESSION);
          return of(null);
        }),
      ),
    );
  }
}
