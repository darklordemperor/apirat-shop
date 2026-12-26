import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { Category } from '../../core/api/api.models';

/** The main categories, and below them those of the chosen one. */
@Component({
  selector: 'app-category-chips',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block space-y-2' },
  template: `
    <nav aria-label="หมวดหมู่สินค้า" i18n-aria-label [class]="row">
      <button
        i18n
        type="button"
        [class]="chipClass(selected() === null)"
        [attr.aria-pressed]="selected() === null"
        (click)="picked.emit(null)"
      >
        ทั้งหมด
      </button>
      @for (category of main(); track category.id) {
        <button
          type="button"
          [class]="chipClass(category.id === openId())"
          [attr.aria-pressed]="category.id === openId()"
          (click)="picked.emit(category.slug)"
        >
          {{ category.name }}
        </button>
      }
    </nav>
    @if (below().length) {
      <nav aria-label="หมวดหมู่ย่อย" i18n-aria-label data-testid="subcategories" [class]="row">
        @for (category of below(); track category.id) {
          <button
            type="button"
            [class]="chipClass(category.slug === selected())"
            [attr.aria-pressed]="category.slug === selected()"
            (click)="picked.emit(category.slug === selected() ? openSlug() : category.slug)"
          >
            {{ category.name }}
          </button>
        }
      </nav>
    }
  `,
})
export class CategoryChipsComponent {
  readonly categories = input.required<readonly Category[]>();
  /** The slug, or null for all products. */
  readonly selected = input.required<string | null>();
  readonly picked = output<string | null>();

  protected readonly row = '-mx-4 flex gap-2 scroll-row px-4 text-sm sm:mx-0 sm:flex-wrap sm:px-0';
  readonly main = computed(() => this.categories().filter(({ parentId }) => parentId === null));
  private readonly current = computed(() =>
    this.categories().find(({ slug }) => slug === this.selected()),
  );
  protected readonly openId = computed(() => this.current()?.parentId ?? this.current()?.id);
  protected readonly openSlug = computed(
    () => this.main().find(({ id }) => id === this.openId())?.slug ?? null,
  );
  readonly below = computed(() => {
    const id = this.openId();
    return id ? this.categories().filter(({ parentId }) => parentId === id) : [];
  });

  protected chipClass(active: boolean): string {
    const base = 'shrink-0 rounded-full border px-3 py-1.5 font-medium ';
    return active
      ? base + 'border-brand-primary text-brand-primary'
      : base + 'border-border-subtle bg-surface-card text-ink-muted hover:text-ink-primary';
  }
}
