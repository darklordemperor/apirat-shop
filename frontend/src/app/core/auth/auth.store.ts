import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, PLATFORM_ID, signal } from '@angular/core';
import { catchError, firstValueFrom, of, switchMap, tap } from 'rxjs';
import { AuthSessionResponse, ShopPermission, ShopRole, StaffMembership } from './auth.models';
import { endPush } from '../browser-app';
import { rememberLanguage } from '../language';
import { RecentSearches } from '../recent-searches';
import { ComparedProducts } from '../compared-products';
import { RecentlyViewed } from '../recently-viewed';

const ANONYMOUS_SESSION: AuthSessionResponse = {
  authenticated: false,
  user: null,
};

@Injectable({ providedIn: 'root' })
export class AuthStore {
  private readonly http = inject(HttpClient);
  private readonly platformId = inject(PLATFORM_ID);
  private readonly document = inject(DOCUMENT);
  private readonly recentlyViewed = inject(RecentlyViewed);
  private readonly recentSearches = inject(RecentSearches);
  private readonly comparedProducts = inject(ComparedProducts);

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

  private readonly membershipState = signal<StaffMembership | null>(null);
  private membershipLoading: Promise<void> | null = null;
  /** The shop of somebody else that the user works for. */
  readonly staffOf = computed(() => (this.isAuthenticated() ? this.membershipState() : null));
  /** As the owner or as staff. */
  readonly worksForShop = computed(() => this.isSeller() || this.staffOf() !== null);

  can(permission: ShopPermission): boolean {
    return this.isSeller() || (this.staffOf()?.permissions.includes(permission) ?? false);
  }

  /** Whether the user works for a shop is not part of the login, which is why it is asked for. */
  membershipLoaded(): Promise<void> {
    return this.membershipLoading ?? Promise.resolve();
  }

  reloadMembership(): Promise<void> {
    this.membershipLoading = firstValueFrom(
      this.http
        .get<readonly StaffMembership[]>('/api/v1/staff-memberships')
        .pipe(catchError(() => of([]))),
    ).then((all) => this.membershipState.set(all.find((one) => one.accepted) ?? null));
    return this.membershipLoading;
  }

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
        if (this.isCustomer() && !this.isSeller()) {
          void this.reloadMembership();
        }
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

  setSessionForTest(session: AuthSessionResponse, membership: StaffMembership | null = null): void {
    this.membershipState.set(membership);
    this.sessionState.set(session);
    this.initializedState.set(true);
  }

  loginWithKeycloak(): void {
    if (isPlatformBrowser(this.platformId)) {
      this.startLogin('');
    }
  }

  /** Keycloak asks for the password again, shows a code to scan, and sends the user back to /security. */
  addAuthenticator(): void {
    this.startLogin('?action=add-authenticator');
  }

  /** The same for a passkey: a fingerprint, a face or the PIN of the device instead of the password. */
  addPasskey(): void {
    this.startLogin('?action=add-passkey');
  }

  removeAuthenticator(id: string): void {
    this.startLogin(`?action=remove-authenticator&credential=${id}`);
  }

  /** Asks an admin for the password and the code again, and comes back to this admin page. */
  confirmLogin(page: string): void {
    this.startLogin(`?action=confirm&page=${encodeURIComponent(page)}`);
  }

  /** The gateway reads the language for the login page, and server.ts for the page after it. */
  private startLogin(query: string): void {
    rememberLanguage(this.document);
    this.document.location.assign('/oauth2/authorization/keycloak' + query);
  }

  async logout(): Promise<void> {
    if (!isPlatformBrowser(this.platformId)) {
      return;
    }
    this.recentlyViewed.clear();
    this.recentSearches.clear();
    this.comparedProducts.clear();
    await endPush().catch(() => undefined);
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
