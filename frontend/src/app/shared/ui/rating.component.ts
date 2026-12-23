import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** "★ 4.7 (12)", or nothing for a product without reviews. */
@Component({
  selector: 'app-rating',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (average(); as stars) {
      <span
        role="img"
        ariaLabel="{{ stars.toFixed(1) }} จาก 5 ดาว {{ count() }} รีวิว"
        i18n-ariaLabel
      >
        <span class="text-brand-primary">★</span>
        <span class="font-semibold text-ink-primary">{{ stars.toFixed(1) }}</span>
        <span class="text-ink-muted"> ({{ count().toLocaleString('en-US') }})</span>
      </span>
    }
  `,
})
export class RatingComponent {
  readonly average = input.required<number | null>();
  readonly count = input.required<number>();
}
