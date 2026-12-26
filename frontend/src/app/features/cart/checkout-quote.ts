import { computed, inject, linkedSignal, resource, Signal } from '@angular/core';
import { CheckoutPreview, PreviewRequest } from '../../core/api/api.models';
import { ShopApi } from '../../core/api/shop-api';

/** As in order-service: it looks at no more of them at once. */
export const MAX_REQUESTED_COUPONS = 5;

/** What order-service asks for the selected goods, again after every change. Undefined for nothing selected. */
export function checkoutQuote(request: Signal<PreviewRequest | undefined>) {
  const api = inject(ShopApi);
  const preview = resource({
    params: () => request(),
    loader: ({ params }) => api.previewCheckout(params),
  });
  /** The latest answer, also while the next one is on its way, so the page does not jump. */
  const quote = linkedSignal<CheckoutPreview | undefined, CheckoutPreview | undefined>({
    source: () => (preview.hasValue() ? preview.value() : undefined),
    computation: (latest, previous) => latest ?? (request() ? previous?.value : undefined),
  });
  const awaiting = computed(() => preview.isLoading() || preview.error() !== undefined || !quote());
  return { preview, quote: quote.asReadonly(), awaiting };
}

/** From an address of the website. */
export function listOf(parameter: string | null): readonly string[] {
  return parameter?.split(',').filter((item) => item !== '') ?? [];
}

/** Null when the address says nothing about them. */
export function idsOf(parameter: string | null): ReadonlySet<string> | null {
  return parameter === null ? null : new Set(listOf(parameter));
}
