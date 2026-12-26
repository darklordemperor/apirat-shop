# Where can a product page load pictures and scripts?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A seller can preview a local photo before upload. The production web server sends a content policy that restricts what a browser may load.

```mermaid
flowchart TD
    A["Express response"] --> B["Content policy"]
    B --> C["Browser checks resource origin"]
```

## How it works

[server.ts · L37–40](../../frontend/src/server.ts#L37-L40)

```typescript
app.set('trust proxy', Number(process.env['TRUSTED_PROXY_HOPS'] ?? 0));
app.use((_req, res, next) => {
  res.set(SECURITY_HEADERS);
  next();
```

Express applies common headers. A nonce identifies permitted scripts and styles. Blob images support previews, connections include the configured login origin and embedding is denied.

[security-headers.ts · L15–27](../../frontend/src/security-headers.ts#L15-L27)

```typescript
export function contentSecurityPolicy(nonce: string, keycloakOrigin: string): string {
  return [
    `default-src 'self'`,
    `script-src 'self' 'nonce-${nonce}'`,
    `style-src 'self' 'nonce-${nonce}'`,
    // blob: is the preview of a picture or a video before the seller uploads it
    `img-src 'self' data: blob:`,
    `media-src 'self' blob:`,
    `connect-src 'self' ${keycloakOrigin}`,
    `object-src 'none'`,
    `base-uri 'self'`,
    `form-action 'self'`,
    `frame-ancestors 'none'`,
```

## Failure and limits

Changing the login host without matching configuration can interrupt a flow. Development server behavior alone cannot validate production headers.

## How to check

Inspect contentSecurityPolicy usage in [server.ts](../../frontend/src/server.ts). On an isolated SSR response check the policy directives without copying the nonce.

Related · [How does a product list behave on a smaller screen?](accessible-grid.md)

---

Previous · [Why do the menus change after loading?](browser-session.md) · Next · [How does a buyer keep the same page in English?](localization.md)
