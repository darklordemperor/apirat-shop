import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ResponseTime } from '../../core/api/api.models';

const HOUR = 60;

/** How often and how fast a shop answers its chats. Shows nothing while too few customers asked. */
@Component({
  selector: 'app-response-time',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (time(); as known) {
      <span class="text-ink-muted" data-testid="response-time">
        <ng-container i18n>ตอบแชต {{ known.answeredPercent }}%</ng-container>
        @if (known.typicalMinutes !== null) {
          · {{ typical(known.typicalMinutes) }}
        }
      </span>
    }
  `,
})
export class ResponseTimeComponent {
  readonly shopId = input.required<string>();
  private readonly loaded = httpResource<{ readonly responseTime: ResponseTime | null }>(
    () => `/api/v1/shops/${this.shopId()}/response-time`,
  );
  readonly time = computed(() =>
    this.loaded.hasValue() ? this.loaded.value().responseTime : null,
  );

  typical(minutes: number): string {
    return minutes <= HOUR
      ? $localize`มักตอบภายใน ${Math.max(5, Math.ceil(minutes / 5) * 5)} นาที`
      : $localize`มักตอบภายใน ${Math.ceil(minutes / HOUR)} ชั่วโมง`;
  }
}
