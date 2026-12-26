import { Injectable } from '@angular/core';
import { RememberedList } from './remembered-list';

/** What somebody searched for. */
@Injectable({ providedIn: 'root' })
export class RecentSearches extends RememberedList {
  constructor() {
    super('recent-searches', 5);
  }
}
