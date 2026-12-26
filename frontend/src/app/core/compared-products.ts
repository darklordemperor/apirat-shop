import { computed, Injectable } from '@angular/core';
import { RememberedList } from './remembered-list';

/** More do not fit next to each other. */
export const MAX_COMPARED = 4;

/** The slugs of the products that somebody wants to see next to each other. */
@Injectable({ providedIn: 'root' })
export class ComparedProducts extends RememberedList {
  readonly full = computed(() => this.items().length >= MAX_COMPARED);

  constructor() {
    super('compared', MAX_COMPARED);
  }
}
