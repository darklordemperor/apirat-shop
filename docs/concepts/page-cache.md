# Why might two visitors see the same older price?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

The Express server saves public HTML for five seconds by default. Simultaneous visitors can share a render, saving CPU during a busy sale.

```mermaid
flowchart TD
    A["Public address"] --> B["Check age and work in flight"]
    B --> C["Reuse or render within capacity"]
```

## How it works

[server.ts · L224–229](../../frontend/src/server.ts#L224-L229)

```typescript
const pages = new PageStore({
  keepMs: Number(process.env['PAGE_CACHE_SECONDS'] ?? 5) * 1000,
  keepWhenBusyMs: 60_000,
  maxPages: 300,
  maxRendering: 20,
});
```

Each process keeps up to 300 pages and limits rendering to 20 at once. A fresh request bypasses the ordinary hit and sharing branches.

[page-store.ts · L41–52](../../frontend/src/page-store.ts#L41-L52)

```typescript
const kept = this.pages.get(address);
const age = kept ? this.now() - kept.at : Infinity;
if (kept && !fresh && age < this.options.keepMs) {
  return kept.page;
}
const shared = this.shared.get(address);
if (shared && !fresh) {
  return shared;
}
if (this.rendering >= this.options.maxRendering) {
  return kept && age < this.options.keepWhenBusyMs ? kept.page : 'busy';
}
```

## Failure and limits

At capacity a kept page under 60 seconds old may win even on a fresh request. Otherwise the store returns busy. Placement recalculates the total.

## How to check

Trace a six-second-old entry with rendering at the cap. Compare the same entry at 61 seconds. This checks branch behavior without generating load.

Related · [Why does a busy customer get 429 while another can browse?](request-limits.md)

---

Previous · [What arrives before Angular starts?](rendering.md) · Next · [Why do the menus change after loading?](browser-session.md)
