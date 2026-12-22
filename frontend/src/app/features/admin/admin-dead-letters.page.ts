import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { DeadLetter } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

const SERVICES = [
  { name: 'order-service', label: 'คำสั่งซื้อ' },
  { name: 'mock-payment-service', label: 'การชำระเงิน' },
  { name: 'inventory-service', label: 'คลังสินค้า' },
  { name: 'catalog-service', label: 'สินค้าและร้านค้า' },
  { name: 'user-service', label: 'ผู้ใช้' },
] as const;

@Component({
  selector: 'app-admin-dead-letters-page',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <p class="mb-3 text-sm text-ink-muted">
      เหตุการณ์ที่ระบบประมวลผลไม่สำเร็จ แก้สาเหตุก่อนแล้วจึงส่งใหม่ โดยเริ่มจากรายการเก่าสุด
    </p>
    @if (error()) {
      <p class="mb-3 text-sm text-brand-pink" role="alert">{{ error() }}</p>
    }
    <div class="space-y-5">
      @for (service of services; track service.name) {
        <section [attr.aria-label]="service.label">
          <h2 class="mb-2 text-sm font-semibold">{{ service.label }}</h2>
          @if (service.letters.error()) {
            <p class="panel text-sm text-brand-pink" role="alert">
              {{ message(service.letters.error()) }}
            </p>
          } @else if (service.letters.hasValue()) {
            <ul class="space-y-2">
              @for (letter of service.letters.value(); track letter.id) {
                <li class="panel flex flex-wrap items-center justify-between gap-3 text-sm">
                  <div class="min-w-0 flex-1">
                    <p class="font-semibold break-all">{{ letter.topic }}</p>
                    <p class="text-xs text-ink-muted">
                      {{ date(letter.failedAt) }} · {{ letter.messageKey }}
                    </p>
                    <p class="mt-1 line-clamp-3 text-xs break-words">{{ letter.error }}</p>
                  </div>
                  <div class="flex gap-2">
                    <app-shop-button
                      [disabled]="busyId() !== ''"
                      (pressed)="decide(service, letter, 'replay')"
                    >
                      ส่งใหม่
                    </app-shop-button>
                    <app-shop-button
                      variant="secondary"
                      [disabled]="busyId() !== ''"
                      (pressed)="decide(service, letter, 'discard')"
                    >
                      ทิ้ง
                    </app-shop-button>
                  </div>
                </li>
              } @empty {
                <li class="panel text-sm text-ink-muted">ไม่มีรายการค้าง</li>
              }
            </ul>
          } @else {
            <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
          }
        </section>
      }
    </div>
  `,
})
export class AdminDeadLettersPageComponent {
  private readonly api = inject(ShopApi);

  readonly services = SERVICES.map((service) => ({
    ...service,
    letters: httpResource<readonly DeadLetter[]>(
      () => `/api/v1/admin/dead-letters/${service.name}`,
    ),
  }));
  readonly busyId = signal('');
  readonly error = signal('');
  readonly message = problemMessage;

  date(value: string): string {
    return new Date(value).toLocaleString('th-TH', { dateStyle: 'medium', timeStyle: 'medium' });
  }

  async decide(
    service: (typeof this.services)[number],
    letter: DeadLetter,
    decision: 'replay' | 'discard',
  ): Promise<void> {
    if (decision === 'discard' && !confirm('ทิ้งเหตุการณ์นี้? ระบบจะไม่ประมวลผลอีก')) {
      return;
    }
    this.busyId.set(letter.id);
    this.error.set('');
    try {
      await this.api.decideDeadLetter(service.name, letter.id, decision);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      service.letters.reload();
      this.busyId.set('');
    }
  }
}
