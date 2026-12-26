# Will my comparison follow me to another computer?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A shopper compares four products. The browser keeps identifiers locally and reads them when the list opens again.

```mermaid
flowchart TD
    A["Choose up to four"] --> B["Browser storage"]
    B --> C["Restore local IDs"]
```

## How it works

[compared-products.ts · L5–14](../../frontend/src/app/core/compared-products.ts#L5-L14)

```typescript
export const MAX_COMPARED = 4;

/** The slugs of the products that somebody wants to see next to each other. */
@Injectable({ providedIn: 'root' })
export class ComparedProducts extends RememberedList {
  readonly full = computed(() => this.items().length >= MAX_COMPARED);

  constructor() {
    super('compared', MAX_COMPARED);
  }
```

The comparison class supplies a storage key and maximum. The shared reader runs only in the browser and filters parsed values to strings.

[remembered-list.ts · L37–46](../../frontend/src/app/core/remembered-list.ts#L37-L46)

```typescript
private read(): readonly string[] {
  if (!this.isBrowser) {
    return [];
  }
  try {
    const items: unknown = JSON.parse(localStorage.getItem(this.key) ?? '[]');
    return Array.isArray(items) ? items.filter((item) => typeof item === 'string') : [];
  } catch {
    return [];
  }
```

The page shows one line for each detail that at least one of the products has. Names match without regard to capital letters, so shops that write "Material" and "material" share a line.

## Failure and limits

Invalid storage becomes an empty list. When persistence is forbidden the selection may last only for the tab. A stored ID does not guarantee availability.

## How to check

Inspect the write catch branch and the limit in ComparedProducts. In a clean browser profile compare the same page in a second profile.

Related · [How does catalog avoid counting a large result on every page?](count-cache.md)

---

Previous · [When does a private search become a popular suggestion?](popular-terms.md) · Next · [Why do related products appear together?](recommendations.md)
