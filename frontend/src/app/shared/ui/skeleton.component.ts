import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * What is loading: cards of the product grid, the page of a product, panels with a picture such as orders, rows of a
 * list, a chart, the fields of a form, the messages of a chat, or lines of text.
 */
export type SkeletonShape =
  'products' | 'product' | 'orders' | 'rows' | 'chart' | 'form' | 'messages' | 'lines';

/** Keeps the place of what is loading, in about its size, so the page does not jump when it arrives. */
@Component({
  selector: 'app-skeleton',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block', role: 'status' },
  template: `
    <span i18n class="sr-only">กำลังโหลด…</span>
    <div aria-hidden="true">
      @switch (shape()) {
        @case ('products') {
          <div class="grid grid-cols-2 gap-3 pt-10 md:grid-cols-3 md:gap-4 xl:grid-cols-5">
            @for (item of items(); track item) {
              <div class="rounded-2xl border border-border-subtle bg-surface-card p-3.5">
                <span class="skeleton aspect-square rounded-xl"></span>
                <span class="skeleton mt-3 h-4"></span>
                <span class="skeleton mt-2 h-3 w-2/3"></span>
                <span class="skeleton mt-4 h-4 w-1/2"></span>
              </div>
            }
          </div>
        }
        @case ('product') {
          <div class="panel grid gap-6 md:grid-cols-2">
            <span class="skeleton aspect-square rounded-xl"></span>
            <div class="space-y-4">
              <span class="skeleton h-3 w-24"></span>
              <span class="skeleton h-6 w-3/4"></span>
              <span class="skeleton h-8 w-32"></span>
              <span class="skeleton h-4 w-48"></span>
              <span class="skeleton h-10 w-64 max-w-full"></span>
            </div>
          </div>
        }
        @case ('orders') {
          <div class="space-y-4">
            @for (item of items(); track item) {
              <div class="panel">
                <span class="skeleton h-5 w-40"></span>
                <span class="skeleton mt-2 h-3 w-28"></span>
                <div class="mt-4 flex gap-3">
                  <span class="skeleton size-16 shrink-0 rounded-xl"></span>
                  <div class="flex-1 space-y-2">
                    <span class="skeleton h-4 w-2/3"></span>
                    <span class="skeleton h-3 w-1/3"></span>
                  </div>
                </div>
              </div>
            }
          </div>
        }
        @case ('rows') {
          <div class="space-y-2">
            @for (item of items(); track item) {
              <div class="panel space-y-2">
                <span class="skeleton h-4 w-1/2"></span>
                <span class="skeleton h-3 w-3/4"></span>
              </div>
            }
          </div>
        }
        @case ('chart') {
          <div class="space-y-4">
            <span class="skeleton h-12 w-48"></span>
            <span class="skeleton h-40"></span>
          </div>
        }
        @case ('form') {
          <div class="space-y-4">
            @for (item of items(); track item) {
              <div>
                <span class="skeleton h-4 w-24"></span>
                <span class="skeleton mt-2 h-9 rounded-xl"></span>
              </div>
            }
            <span class="skeleton h-9 w-28 rounded-xl"></span>
          </div>
        }
        @case ('messages') {
          <div class="space-y-3">
            @for (item of items(); track item) {
              <span class="skeleton h-9 w-3/5 rounded-2xl even:ml-auto even:w-2/5"></span>
            }
          </div>
        }
        @case ('lines') {
          <div class="space-y-2">
            @for (item of items(); track item) {
              <span class="skeleton h-4 last:w-2/3"></span>
            }
          </div>
        }
      }
    </div>
  `,
})
export class SkeletonComponent {
  readonly shape = input.required<SkeletonShape>();
  readonly count = input(3);
  protected readonly items = computed(() => Array.from({ length: this.count() }, (_, i) => i));
}
