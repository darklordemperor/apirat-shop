# What arrives before Angular starts?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A shared product link should show a product on first load. Server-side rendering produces HTML, then hydration connects Angular interactions in the browser.

```mermaid
flowchart TD
    A["Public URL"] --> B["Server HTML"]
    B --> C["Hydrated controls"]
```

## How it works

[app.routes.server.ts · L7–15](../../frontend/src/app/app.routes.server.ts#L7-L15)

```typescript
export const serverRoutes: ServerRoute[] = [
  ...['', 'products/:slug', 'shops/:id'].map(onServer),
  ...[
    'compare',
    'cart',
    'checkout',
    'checkout/**',
    'orders/**',
    'membership',
```

The server list includes home, product and shop pages. Cart and checkout run on the client. The router and HTTP providers join the hydrated app at startup.

[app.config.ts · L17–23](../../frontend/src/app/app.config.ts#L17-L23)

```typescript
provideBrowserGlobalErrorListeners(),
{ provide: ErrorHandler, useClass: ReportingErrorHandler },
provideRouter(routes),
{ provide: TitleStrategy, useExisting: PageTitleStrategy },
provideClientHydration(),
provideHttpClient(
  withFetch(),
```

## Failure and limits

The wildcard server route has status 404. Adding only a lazy client route can leave a direct visit broken.

## How to check

Compare both route lists for checkout and products. Look for the fallback at the end of [app.routes.server.ts](../../frontend/src/app/app.routes.server.ts).

Related · [Why do the menus change after loading?](browser-session.md)

---

Previous · [Why does a busy customer get 429 while another can browse?](request-limits.md) · Next · [Why might two visitors see the same older price?](page-cache.md)
