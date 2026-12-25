# Why does saving a photo first make a GET request?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

A browser can attach a session cookie automatically. A separate request token helps the gateway check writes made with that session.

```mermaid
flowchart TD
    A["Fetch CSRF cookie"] --> B["Attach matching header"]
    B --> C["Send mutation"]
```

## How it works

[api-writer.ts · L21–24](../../frontend/src/app/core/api/api-writer.ts#L21-L24)

```typescript
/** The gateway only issues the XSRF-TOKEN cookie on request, so ask for it before every write. */
protected send<T>(request: () => Observable<T>): Promise<T> {
  return firstValueFrom(this.http.get('/api/v1/auth/csrf').pipe(switchMap(request)));
}
```

ApiWriter waits for the CSRF endpoint before subscribing to the mutation. Angular pairs the readable token cookie with the configured header. The login cookie stays HttpOnly.

[app.config.ts · L21–28](../../frontend/src/app/app.config.ts#L21-L28)

```typescript
provideClientHydration(),
provideHttpClient(
  withFetch(),
  withXsrfConfiguration({
    cookieName: 'XSRF-TOKEN',
    headerName: 'X-XSRF-TOKEN',
  }),
  withInterceptors([bffCredentialsInterceptor]),
```

## Failure and limits

If token loading fails the write never starts. A later network failure can leave the result uncertain. Read current state before resubmitting.

## How to check

Compare the names here with the gateway cookie repository and AuthSessionController. Expect the token endpoint under /api/v1/auth, separate from session lookup.

Related · [What does resetting the second step remove?](account-recovery.md)

---

Previous · [Why can the shop ask me to sign in again before eight hours?](sessions.md) · Next · [What if Keycloak goes offline during shopping?](login-keys.md)
