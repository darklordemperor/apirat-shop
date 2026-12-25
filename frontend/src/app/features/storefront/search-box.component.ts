import { httpResource } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  input,
  linkedSignal,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { Router } from '@angular/router';
import { SearchSuggestions } from '../../core/api/api.models';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { RecentSearches } from '../../core/recent-searches';
import { ProductImageComponent } from '../../shared/ui/product-image.component';

const WAIT_MS = 250;

interface Suggestion {
  readonly key: string;
  readonly label: string;
  /** What it is, for everything that is not a product. */
  readonly kind: string;
  readonly imageUrl?: string | null;
  readonly go: () => void;
}

/**
 * The search field with suggestions, or with earlier and popular searches while it is empty. Arrow keys choose one, and  Enter without a choice searches as always.
 */
@Component({
  selector: 'app-search-box',
  imports: [ProductImageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'relative min-w-0 flex-1', '(focusout)': 'close($event)' },
  template: `
    <input
      #field
      type="search"
      name="q"
      role="combobox"
      autocomplete="off"
      aria-autocomplete="list"
      aria-controls="search-suggestions"
      aria-label="ค้นหาสินค้าหรือร้านค้า"
      i18n-aria-label
      placeholder="ค้นหาสินค้าหรือร้านค้า"
      i18n-placeholder
      maxlength="100"
      class="field-input w-full"
      [value]="value()"
      [attr.aria-expanded]="shown().length > 0"
      [attr.aria-activedescendant]="chosen() === null ? null : 'suggestion-' + chosen()"
      (focus)="start(field.value)"
      (input)="type(field.value)"
      (keydown.arrowdown)="move($event, 1)"
      (keydown.arrowup)="move($event, -1)"
      (keydown.escape)="open.set(false)"
      (keydown.enter)="choose($event)"
    />
    <div
      id="search-suggestions"
      role="listbox"
      aria-label="คำแนะนำ"
      i18n-aria-label
      class="absolute inset-x-0 top-full z-20 mt-1 max-h-96 overflow-y-auto rounded-xl border border-border-subtle bg-surface-card py-1 text-sm shadow-lg empty:hidden"
    >
      @for (item of shown(); track item.key) {
        <!-- The focus stays in the field above, which handles the keys -->
        <!-- eslint-disable-next-line @angular-eslint/template/click-events-have-key-events, @angular-eslint/template/interactive-supports-focus -->
        <div
          role="option"
          class="flex cursor-pointer items-center gap-3 px-3 py-2 hover:bg-surface-canvas"
          [id]="'suggestion-' + $index"
          [class.bg-surface-canvas]="$index === chosen()"
          [attr.aria-selected]="$index === chosen()"
          (mousedown)="$event.preventDefault()"
          (click)="pick(item)"
        >
          @if (item.kind) {
            <span class="shrink-0 text-xs text-ink-muted">{{ item.kind }}</span>
          } @else {
            <app-product-image
              class="w-9 shrink-0"
              [name]="item.label"
              [url]="item.imageUrl ?? null"
              [lazy]="true"
            />
          }
          <span class="min-w-0 truncate">{{ item.label }}</span>
        </div>
      }
    </div>
  `,
})
export class SearchBoxComponent {
  private readonly router = inject(Router);
  private readonly api = inject(ShopApi);
  private readonly auth = inject(AuthStore);
  private readonly recent = inject(RecentSearches);
  private readonly field = viewChild.required<ElementRef<HTMLInputElement>>('field');

  /** The text of the results on the page. */
  readonly value = input('');
  readonly categoryPicked = output<string>();
  /** An earlier or a popular search was chosen. */
  readonly searched = output<string>();

  readonly open = signal(false);
  private readonly typed = signal('');
  private readonly suggestions = httpResource<SearchSuggestions>(() =>
    this.typed() ? { url: '/api/v1/products/suggestions', params: { q: this.typed() } } : undefined,
  );
  /** Asked for once, when somebody first goes to the empty field. */
  private readonly started = signal(false);
  private readonly popular = httpResource<readonly string[]>(() =>
    this.started() ? '/api/v1/products/popular-searches' : undefined,
  );
  readonly shown = computed<readonly Suggestion[]>(() => {
    if (!this.open()) {
      return [];
    }
    if (!this.typed()) {
      return this.earlier(this.recent.items(), this.popular.hasValue() ? this.popular.value() : []);
    }
    return this.suggestions.hasValue() ? this.toList(this.suggestions.value()) : [];
  });
  readonly chosen = linkedSignal<readonly Suggestion[], number | null>({
    source: this.shown,
    computation: () => null,
  });
  private timer?: ReturnType<typeof setTimeout>;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  text(): string {
    return this.field().nativeElement.value;
  }

  /** Keeps what is searched for now, here and as one of many. */
  remember(): void {
    const text = this.text().trim();
    if (text) {
      this.recent.add(text);
      if (this.auth.isAuthenticated()) {
        this.api.countSearch(text).catch(() => undefined);
      }
    }
  }

  start(text: string): void {
    if (!text) {
      this.typed.set('');
      this.started.set(true);
      this.open.set(true);
    }
  }

  type(text: string): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => {
      this.typed.set(text.trim());
      this.open.set(true);
    }, WAIT_MS);
  }

  move(event: Event, step: number): void {
    const count = this.shown().length;
    if (count > 0) {
      event.preventDefault();
      const from = this.chosen() ?? (step > 0 ? -1 : 0);
      this.chosen.set((from + step + count) % count);
    }
  }

  choose(event: Event): void {
    clearTimeout(this.timer);
    const item = this.shown()[this.chosen() ?? -1];
    if (item) {
      event.preventDefault();
      this.pick(item);
    }
    this.open.set(false);
  }

  pick(item: Suggestion): void {
    this.open.set(false);
    item.go();
  }

  close(event: FocusEvent): void {
    if (!(event.currentTarget as HTMLElement).contains(event.relatedTarget as Node | null)) {
      clearTimeout(this.timer);
      this.open.set(false);
    }
  }

  private earlier(recent: readonly string[], popular: readonly string[]): readonly Suggestion[] {
    const search = (text: string, kind: string): Suggestion => ({
      key: text,
      label: text,
      kind,
      go: () => {
        this.field().nativeElement.value = text;
        this.searched.emit(text);
      },
    });
    const known = new Set(recent.map((text) => text.toLowerCase()));
    return [
      ...recent.map((text) => search(text, $localize`เคยค้นหา`)),
      ...(recent.length > 0
        ? [
            {
              key: ' clear',
              label: $localize`ล้างประวัติการค้นหา`,
              kind: '✕',
              go: () => this.recent.clear(),
            },
          ]
        : []),
      ...popular.filter((text) => !known.has(text)).map((text) => search(text, $localize`ยอดนิยม`)),
    ];
  }

  private toList({ products, categories, shops }: SearchSuggestions): readonly Suggestion[] {
    return [
      ...categories.map((category) => ({
        key: category.id,
        label: category.name,
        kind: $localize`หมวดหมู่`,
        go: () => {
          this.field().nativeElement.value = '';
          this.categoryPicked.emit(category.slug);
        },
      })),
      ...shops.map((shop) => ({
        key: shop.id,
        label: shop.name,
        kind: $localize`ร้าน`,
        go: () => void this.router.navigate(['/shops', shop.id]),
      })),
      ...products.map((product) => ({
        key: product.id,
        label: product.name,
        kind: '',
        imageUrl: product.imageUrl,
        go: () => void this.router.navigate(['/products', product.slug]),
      })),
    ];
  }
}
