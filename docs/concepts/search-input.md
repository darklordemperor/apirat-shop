# Does every keystroke ask the server?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A buyer types a product name quickly. Debouncing waits for a pause before updating the query.

```mermaid
flowchart TD
    A["New text"] --> B["Replace pending timer"]
    B --> C["Fetch suggestions"]
```

## How it works

[search-box.component.ts · L113–121](../../frontend/src/app/features/storefront/search-box.component.ts#L113-L121)

```typescript
private readonly typed = signal('');
private readonly suggestions = httpResource<SearchSuggestions>(() =>
  this.typed() ? { url: '/api/v1/products/suggestions', params: { q: this.typed() } } : undefined,
);
/** Asked for once, when somebody first goes to the empty field. */
private readonly started = signal(false);
private readonly popular = httpResource<readonly string[]>(() =>
  this.started() ? '/api/v1/products/popular-searches' : undefined,
);
```

The timer replaces an earlier pending change. A nonempty value activates suggestions. Starting an empty search separately enables popular terms.

[search-box.component.ts · L164–170](../../frontend/src/app/features/storefront/search-box.component.ts#L164-L170)

```typescript
type(text: string): void {
  clearTimeout(this.timer);
  this.timer = setTimeout(() => {
    this.typed.set(text.trim());
    this.open.set(true);
  }, WAIT_MS);
}
```

## Failure and limits

Clearing a timer cannot recall a request already sent. The component also clears pending work when destroyed.

## How to check

Check the DestroyRef callback and type method. In a local browser compare rapid typing with pauses in the suggestions request list.

Related · [How does a buyer keep the same page in English?](localization.md)

---

Previous · [How does a product list behave on a smaller screen?](accessible-grid.md) · Next · [Why can a search find a similar spelling?](catalog-query.md)
