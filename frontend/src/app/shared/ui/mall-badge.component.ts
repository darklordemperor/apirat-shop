import { ChangeDetectionStrategy, Component } from '@angular/core';

/** Marks a shop that an admin accepted into Apirat Mall. */
@Component({
  selector: 'app-mall-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span
    class="inline-block rounded bg-brand-pink px-1.5 py-0.5 text-[0.625rem] leading-none font-bold text-white"
    data-testid="mall-badge"
    >Mall</span
  >`,
})
export class MallBadgeComponent {}
