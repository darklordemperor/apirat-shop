# How does a buyer keep the same page in English?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

The shop ships separate Thai and English builds. Switching language constructs a new path, while a cookie remembers the preference.

```mermaid
flowchart TD
    A["Choose English"] --> B["Localized path"]
    B --> C["Browser loads English build"]
```

## How it works

[language.ts · L8–15](../../frontend/src/app/core/language.ts#L8-L15)

```typescript
export function pathIn(language: 'th' | 'en', path: string): string {
  return PREFIXES[language] + path;
}

/** The same page in another language. server.ts remembers the choice and takes `lang` out of the address again. */
export function linkTo(language: 'th' | 'en', path: string): string {
  return `${pathIn(language, path)}${path.includes('?') ? '&' : '?'}lang=${language}`;
}
```

The helper retains the current path and chooses a locale prefix. Express records the selection. Thai uses the root path and English uses /en/.

[server.ts · L198–204](../../frontend/src/server.ts#L198-L204)

```typescript
}
url.searchParams.delete('lang');
res
  .cookie('lang', language, { maxAge: 31_536_000_000, sameSite: 'lax' })
  .set('Cache-Control', 'no-store')
  // Browsers drop "/.". Without it, a path with two slashes, as from "/x/..//other.site", would be another website
  .redirect(302, `/.${url.pathname}${url.search}`);
```

## Failure and limits

The development server shows Thai only. The production build treats missing translations as errors, so updating a template also requires the English catalog.

## How to check

Run npm.cmd --prefix frontend run build at the root. Expect localized output and check the language switch on a page with query parameters.

Related · [Does every keystroke ask the server?](search-input.md)

---

Previous · [Where can a product page load pictures and scripts?](browser-policy.md) · Next · [How does a product list behave on a smaller screen?](accessible-grid.md)
