import { isPlatformBrowser } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  PLATFORM_ID,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { ComparedProducts, MAX_COMPARED } from '../../core/compared-products';

/** Puts the product of a page next to others. Only the browser knows which ones, so it appears there. */
@Component({
  selector: 'app-compare-button',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  // The height is there from the start, so nothing moves
  host: { class: 'flex min-h-6 flex-wrap items-center gap-x-4 gap-y-1 text-sm' },
  template: `
    @if (isBrowser) {
      @if (compared.full() && !chosen()) {
        <span i18n class="text-ink-muted">เปรียบเทียบได้ครั้งละ {{ max }} ชิ้น</span>
      } @else {
        <button
          type="button"
          class="font-semibold text-brand-primary hover:underline"
          [attr.aria-pressed]="chosen()"
          (click)="toggle()"
        >
          @if (chosen()) {
            <ng-container i18n>✓ อยู่ในรายการเปรียบเทียบ</ng-container>
          } @else {
            <ng-container i18n>เปรียบเทียบสินค้านี้</ng-container>
          }
        </button>
      }
      @if (compared.items().length; as count) {
        <a i18n routerLink="/compare" class="text-ink-muted underline hover:text-ink-primary">
          ดูการเปรียบเทียบ ({{ count }})
        </a>
      }
    }
  `,
})
export class CompareButtonComponent {
  readonly slug = input.required<string>();
  protected readonly compared = inject(ComparedProducts);
  protected readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  protected readonly max = MAX_COMPARED;
  readonly chosen = computed(() => this.compared.items().includes(this.slug()));

  toggle(): void {
    if (this.chosen()) {
      this.compared.remove(this.slug());
    } else {
      this.compared.add(this.slug());
    }
  }
}
