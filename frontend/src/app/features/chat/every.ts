import { DOCUMENT } from '@angular/common';
import { DestroyRef, inject } from '@angular/core';

/** Repeats something while the component lives and the user looks at the page. */
export function every(milliseconds: number, action: () => void): void {
  const document = inject(DOCUMENT);
  const timer = setInterval(() => {
    if (document.visibilityState === 'visible') {
      action();
    }
  }, milliseconds);
  inject(DestroyRef).onDestroy(() => clearInterval(timer));
}
