export const PRODUCT_SORT_OPTIONS = [
  { value: 'NEWEST', label: $localize`มาใหม่` },
  { value: 'BEST_SELLING', label: $localize`ขายดี` },
  { value: 'TOP_RATED', label: $localize`คะแนนสูงสุด` },
  { value: 'PRICE_ASC', label: $localize`ราคาต่ำ → สูง` },
  { value: 'PRICE_DESC', label: $localize`ราคาสูง → ต่ำ` },
] as const;

/** Only for a search. It is what the backend does without a sort. */
export const BEST_MATCH = { value: '', label: $localize`ตรงที่สุด` } as const;

export const PRODUCT_PAGE_SIZE = 20;

/** The sort from the URL, or null when it is missing or unknown. */
export function knownSort(value: string | null): string | null {
  return PRODUCT_SORT_OPTIONS.some((option) => option.value === value) ? value : null;
}

/** The zero-based page from the URL; anything unusable is the first page. */
export function pageNumber(value: string | null): number {
  return Math.max(0, Math.trunc(Number(value) || 0));
}
