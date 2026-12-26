import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** The stars of one review. */
@Component({
  selector: 'app-stars',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span role="img" ariaLabel="{{ stars() }} จาก 5 ดาว" i18n-ariaLabel>
      <span class="text-brand-primary">{{ '★'.repeat(stars()) }}</span><span
        class="text-border-subtle"
        >{{ '★'.repeat(5 - stars()) }}</span
      >
    </span>
  `,
})
export class StarsComponent {
  readonly stars = input.required<number>();
}
