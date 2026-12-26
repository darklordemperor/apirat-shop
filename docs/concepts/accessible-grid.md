# How does a product list behave on a smaller screen?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

Buyers need to scan the same list on a phone or desktop. Grid classes change the column count while the product ID keeps each tile associated with its item.

```mermaid
flowchart TD
    A["Viewport width"] --> B["Responsive grid"]
    B --> C["Cards tracked by product ID"]
```

## How it works

[product-grid.component.ts · L41–49](../../frontend/src/app/features/storefront/product-grid.component.ts#L41-L49)

```typescript
  <p class="text-sm text-danger" role="alert">{{ wishlist.error() }}</p>
}
<!-- Mobile-first product grid: 2 cols mobile, 3 cols tablet, 5 cols desktop -->
<div
  data-testid="product-grid"
  class="grid grid-cols-2 gap-3 md:grid-cols-3 md:gap-4 xl:grid-cols-5"
>
  @for (item of products().items; track item.id) {
    <article
```

The layout starts with two columns, then moves to three and five. Errors use an alert role. Playwright runs axe checks and switches the document to dark mode.

[accessibility.spec.ts · L25–31](../../frontend/e2e/accessibility.spec.ts#L25-L31)

```typescript
const { violations } = await new AxeBuilder({ page })
  .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
  .analyze();
// The dark mode changes nothing but colours
await page.evaluate(() => {
  document.documentElement.dataset['theme'] = 'dark';
});
```

## Failure and limits

Automated rules cannot establish keyboard usability. Slow loading and long translated titles can expose problems at narrow widths.

## How to check

Read the tested page list in [accessibility.spec.ts](../../frontend/e2e/accessibility.spec.ts). On a disposable demo, tab through cards and compare focus visibility after switching the theme.

Related · [Where can a product page load pictures and scripts?](browser-policy.md)

---

Previous · [How does a buyer keep the same page in English?](localization.md) · Next · [Does every keystroke ask the server?](search-input.md)
