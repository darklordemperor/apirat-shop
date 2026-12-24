import { Injectable } from '@angular/core';
import { RememberedList } from './remembered-list';

/** One more than a page shows, because the product of the page itself is left out. */
const KEPT = 13;

/** The ids of the products that somebody looked at. */
@Injectable({ providedIn: 'root' })
export class RecentlyViewed extends RememberedList {
  constructor() {
    super('recently-viewed', KEPT);
  }
}
