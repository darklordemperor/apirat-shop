# Why do the menus change after loading?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

The public page can appear before the buyer’s identity is known. A signal holds session state and computed values derive the available roles.

```mermaid
flowchart TD
    A["Initial anonymous state"] --> B["Session lookup"]
    B --> C["Derived menu roles"]
```

## How it works

[auth.store.ts · L30–39](../../frontend/src/app/core/auth/auth.store.ts#L30-L39)

```typescript
readonly session = this.sessionState.asReadonly();
readonly loading = this.loadingState.asReadonly();
readonly initialized = this.initializedState.asReadonly();

readonly isAuthenticated = computed(() => this.sessionState().authenticated);
readonly currentUser = computed(() => this.sessionState().user);
readonly roles = computed<readonly ShopRole[]>(() => this.sessionState().user?.roles ?? []);
readonly isCustomer = computed(() => this.roles().includes('CUSTOMER'));
readonly isSeller = computed(() => this.roles().includes('SELLER'));
readonly isAdmin = computed(() => this.roles().includes('ADMIN'));
```

The browser asks for its session and updates one shared signal. Role checks read the derived values. An authenticated response also triggers profile provisioning.

[auth.store.ts · L83–94](../../frontend/src/app/core/auth/auth.store.ts#L83-L94)

```typescript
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
```

## Failure and limits

A failed session read maps to anonymous. A missing menu alone cannot distinguish a logout from a gateway outage.

## How to check

Compare the browser guard at the top of refreshSession with catchError. In an isolated browser inspect only the response status and subsequent menu.

Related · [What arrives before Angular starts?](rendering.md)

---

Previous · [Why might two visitors see the same older price?](page-cache.md) · Next · [Where can a product page load pictures and scripts?](browser-policy.md)
