import { isPlatformBrowser } from '@angular/common';
import { inject, PLATFORM_ID, signal } from '@angular/core';

/** A short list of texts, latest first. Only this browser remembers it. */
export abstract class RememberedList {
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly itemsState;
  readonly items;

  protected constructor(
    private readonly key: string,
    private readonly kept: number,
  ) {
    this.itemsState = signal(this.read());
    this.items = this.itemsState.asReadonly();
  }

  add(added: string): void {
    // Read again: another tab may have added some
    const items = [added, ...this.read().filter((item) => item !== added)].slice(0, this.kept);
    this.itemsState.set(items);
    this.write(() => localStorage.setItem(this.key, JSON.stringify(items)));
  }

  remove(removed: string): void {
    const items = this.read().filter((item) => item !== removed);
    this.itemsState.set(items);
    this.write(() => localStorage.setItem(this.key, JSON.stringify(items)));
  }

  /** Also on logout: the next user must not see them. */
  clear(): void {
    this.itemsState.set([]);
    this.write(() => localStorage.removeItem(this.key));
  }

  private read(): readonly string[] {
    if (!this.isBrowser) {
      return [];
    }
    try {
      const items: unknown = JSON.parse(localStorage.getItem(this.key) ?? '[]');
      return Array.isArray(items) ? items.filter((item) => typeof item === 'string') : [];
    } catch {
      return [];
    }
  }

  private write(change: () => void): void {
    if (this.isBrowser) {
      try {
        change();
      } catch {
        // Browsers can forbid it. Then the list lasts until the tab is closed
      }
    }
  }
}
