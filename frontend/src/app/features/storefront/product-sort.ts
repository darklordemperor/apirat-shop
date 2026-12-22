export const PRODUCT_SORT_OPTIONS = [
  { value: 'NEWEST', label: 'มาใหม่' },
  { value: 'PRICE_ASC', label: 'ราคาต่ำ → สูง' },
  { value: 'PRICE_DESC', label: 'ราคาสูง → ต่ำ' },
] as const;

export const PRODUCT_PAGE_SIZE = 20;

/** The sort from the URL, or null when it is missing or unknown. */
export function knownSort(value: string | null): string | null {
  return PRODUCT_SORT_OPTIONS.some((option) => option.value === value) ? value : null;
}

/** The zero-based page from the URL; anything unusable is the first page. */
export function pageNumber(value: string | null): number {
  return Math.max(0, Math.trunc(Number(value) || 0));
}
