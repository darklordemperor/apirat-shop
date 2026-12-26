import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { ParcelStep, Shipment } from '../../core/api/api.models';
import { formatDateTime } from '../../shared/format-date-time';
import { CARRIER_LABELS } from './order-status';

const STEPS: Record<ParcelStep, string> = {
  PICKED_UP: $localize`ขนส่งรับพัสดุแล้ว`,
  SORTED: $localize`ถึงศูนย์คัดแยก`,
  OUT_FOR_DELIVERY: $localize`กำลังนำส่ง`,
  DELIVERED: $localize`ส่งถึงแล้ว`,
};

/** Who brings a parcel, and how far it is. */
@Component({
  selector: 'app-parcel-progress',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block text-xs text-ink-muted' },
  template: `
    <p>
      {{ carriers[shipment().carrier] }}
      @if (shipment().trackingNumber; as number) {
        <ng-container i18n>· เลขพัสดุ </ng-container>
        <span class="font-mono text-ink-primary select-all">{{ number }}</span>
      }
    </p>
    @if (shipment().progress; as progress) {
      <details class="mt-1" [open]="open()" data-testid="parcel">
        <summary class="cursor-pointer font-medium text-ink-primary">{{ now() }}</summary>
        <ol class="mt-2 grid grid-cols-4 gap-1">
          @for (step of steps(); track step.label) {
            <li [attr.aria-current]="$index === progress.length - 1 ? 'step' : null">
              <span
                class="block h-1.5 rounded-full"
                [class]="step.at ? 'bg-brand-primary' : 'bg-border-subtle'"
              ></span>
              <span class="mt-1 block" [class.text-ink-primary]="step.at">{{ step.label }}</span>
              @if (step.at) {
                <span class="block">{{ dateTime(step.at) }}</span>
              }
            </li>
          }
        </ol>
      </details>
    }
  `,
})
export class ParcelProgressComponent {
  readonly shipment = input.required<Shipment>();
  /** Whether it shows every step from the beginning. */
  readonly open = input(false);

  readonly carriers = CARRIER_LABELS;
  readonly dateTime = formatDateTime;
  readonly now = computed(() => {
    const latest = this.shipment().progress?.at(-1);
    return latest ? STEPS[latest.step] : $localize`รอขนส่งเข้ารับพัสดุ`;
  });
  readonly steps = computed(() =>
    (Object.keys(STEPS) as ParcelStep[]).map((step) => ({
      label: STEPS[step],
      at: this.shipment().progress?.find((reached) => reached.step === step)?.at,
    })),
  );
}
