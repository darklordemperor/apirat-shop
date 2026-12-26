import { DOCUMENT } from '@angular/common';
import { inject, Injectable } from '@angular/core';

export type Theme = 'light' | 'dark';

/** Light or dark. server.ts puts the choice into the page, so it has the right colours before any script runs. */
@Injectable({ providedIn: 'root' })
export class ThemeSwitch {
  private readonly document = inject(DOCUMENT);

  /** Whoever chooses what the system has anyway follows the system again. */
  toggle(): void {
    const system: Theme = this.document.defaultView?.matchMedia('(prefers-color-scheme: dark)')
      .matches
      ? 'dark'
      : 'light';
    const root = this.document.documentElement;
    const next: Theme = (root.dataset['theme'] ?? system) === 'dark' ? 'light' : 'dark';
    if (next === system) {
      delete root.dataset['theme'];
      this.document.cookie = 'theme=; path=/; max-age=0; samesite=lax';
    } else {
      root.dataset['theme'] = next;
      this.document.cookie = `theme=${next}; path=/; max-age=31536000; samesite=lax`;
    }
  }
}
