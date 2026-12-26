const PRICE = /^\d{1,10}(\.\d{1,2})?$/;

/** The price from the URL or a field, or null when the catalog would not accept it. */
export function knownPrice(value: string | null): string | null {
  const text = value?.trim() ?? '';
  return PRICE.test(text) ? text : null;
}

/** URL parameters for the two fields; it does not matter which one holds the lower price. */
export function priceRange(
  from: string,
  to: string,
): { minPrice: string | null; maxPrice: string | null } {
  const minPrice = knownPrice(from);
  const maxPrice = knownPrice(to);
  return minPrice !== null && maxPrice !== null && Number(minPrice) > Number(maxPrice)
    ? { minPrice: maxPrice, maxPrice: minPrice }
    : { minPrice, maxPrice };
}
