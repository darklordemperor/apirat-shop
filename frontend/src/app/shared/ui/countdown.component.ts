import { isPlatformBrowser } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  effect,
  inject,
  input,
  output,
  PLATFORM_ID,
  signal,
} from '@angular/core';

const DAY = 24 * 60 * 60;

/** The time left until a moment, second by second. */
@Component({
  selector: 'app-countdown',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'font-mono tabular-nums', role: 'timer' },
  template: `{{ text() }}`,
})
export class CountdownComponent {
  readonly until = input.required<string>();
  /** Once for each moment. */
  readonly finished = output();

  private readonly now = signal(Date.now());
  private readonly left = computed(() =>
    Math.max(0, Math.ceil((Date.parse(this.until()) - this.now()) / 1000)),
  );
  readonly text = computed(() => {
    const seconds = this.left();
    const days = Math.floor(seconds / DAY);
    const clock = [
      Math.floor((seconds % DAY) / 3600),
      Math.floor((seconds % 3600) / 60),
      seconds % 60,
    ]
      .map((part) => String(part).padStart(2, '0'))
      .join(':');
    return days > 0 ? $localize`${days} วัน ${clock}` : clock;
  });

  constructor() {
    if (isPlatformBrowser(inject(PLATFORM_ID))) {
      const timer = setInterval(() => this.now.set(Date.now()), 1000);
      inject(DestroyRef).onDestroy(() => clearInterval(timer));
      const over = computed(() => (this.left() === 0 ? this.until() : null));
      effect(() => {
        if (over() !== null) {
          this.finished.emit();
        }
      });
    }
  }
}
