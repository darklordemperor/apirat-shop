import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BookDifference } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { ReasonFormComponent } from './reason-form.component';

const SERVICES = [
  { name: 'mock-payment-service', label: $localize`เงิน` },
  { name: 'inventory-service', label: $localize`สต็อก` },
] as const;

const KINDS: Record<string, string> = {
  PAYMENT: $localize`ยอดที่ลูกค้าจ่าย`,
  REFUND: $localize`ยอดคืนเงิน`,
  REFUND_STATUS: $localize`สถานะการคืนเงิน`,
  SALE: $localize`รายรับของร้านก่อนหักค่าธรรมเนียม`,
  STOCK_TAKEN: $localize`จำนวนที่ตัดจากสต็อก`,
  STOCK_BACK: $localize`จำนวนที่คืนเข้าสต็อกเมื่อยกเลิก`,
};

/** Where money and stock are not what the orders say. An admin looks into it; nothing is corrected from here. */
@Component({
  selector: 'app-admin-books-page',
  imports: [ReasonFormComponent, RouterLink, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mb-3 flex flex-wrap items-center justify-between gap-3">
      <p i18n class="min-w-0 flex-1 text-sm text-ink-muted">
        ทุกคืนระบบเทียบคำสั่งซื้อกับเงินและสต็อก รายการที่ไม่ตรงจะอยู่ที่นี่ และหายไปเองเมื่อแก้ให้ตรงแล้ว
      </p>
      <app-shop-button i18n variant="secondary" [disabled]="busy()" (pressed)="check()">
        ตรวจตอนนี้
      </app-shop-button>
    </div>
    @if (sent() !== null) {
      <p class="mb-3 text-sm" role="status">
        <ng-container i18n>ส่งให้ตรวจแล้ว {{ sent() }} รายการ ผลจะขึ้นในไม่กี่วินาที</ng-container>
        <button i18n type="button" class="ml-2 text-brand-primary underline" (click)="reload()">
          โหลดผลใหม่
        </button>
      </p>
    }
    @if (error()) {
      <p class="mb-3 text-sm text-danger" role="alert">{{ error() }}</p>
    }
    <div class="space-y-5">
      @for (service of services; track service.name) {
        <section [attr.aria-label]="service.label">
          <h2 class="mb-2 text-sm font-semibold">{{ service.label }}</h2>
          @if (service.differences.error()) {
            <p class="panel text-sm text-danger" role="alert">
              {{ message(service.differences.error()) }}
            </p>
          } @else if (service.differences.hasValue()) {
            <ul class="space-y-2">
              @for (difference of service.differences.value(); track difference.id) {
                <li class="panel text-sm">
                  <div class="flex flex-wrap items-start justify-between gap-3">
                    <div class="min-w-0 flex-1">
                      <p class="font-semibold">{{ kind(difference.kind) }}</p>
                      <p>
                        <ng-container i18n>ตามคำสั่งซื้อ:</ng-container>
                        {{ difference.expected ?? '–' }}
                        <span aria-hidden="true">·</span>
                        <ng-container i18n>ที่บันทึกจริง:</ng-container>
                        <strong class="text-danger">{{ difference.found ?? '–' }}</strong>
                      </p>
                      <p class="mt-1 text-xs break-all text-ink-muted">
                        <ng-container i18n>พบเมื่อ</ng-container> {{ date(difference.foundAt) }}
                        <span aria-hidden="true">·</span>
                        <ng-container i18n>การชำระเงิน</ng-container> {{ difference.checkoutId }}
                        @if (difference.referenceId !== difference.checkoutId) {
                          <span aria-hidden="true">·</span>
                          @if (difference.kind.startsWith('STOCK')) {
                            <ng-container i18n>ตัวเลือกสินค้า</ng-container>
                            {{ difference.referenceId }}
                          } @else {
                            <a
                              class="text-brand-primary underline"
                              routerLink="/admin/orders"
                              [queryParams]="{ q: difference.referenceId.slice(0, 8) }"
                              ><ng-container i18n>คำสั่งซื้อ</ng-container>
                              {{ difference.referenceId.slice(0, 8).toUpperCase() }}</a
                            >
                          }
                        }
                      </p>
                    </div>
                    @if (settlingId() !== difference.id) {
                      <app-shop-button
                        i18n
                        variant="secondary"
                        [disabled]="busy()"
                        (pressed)="settlingId.set(difference.id)"
                      >
                        จัดการแล้ว
                      </app-shop-button>
                    }
                  </div>
                  @if (settlingId() === difference.id) {
                    <app-reason-form
                      class="mt-3"
                      [warning]="warning"
                      [confirmLabel]="confirmLabel"
                      [placeholder]="placeholder"
                      [busy]="busy()"
                      (confirmed)="settle(service.name, difference, $event)"
                      (cancelled)="settlingId.set('')"
                    />
                  }
                </li>
              } @empty {
                <li i18n class="panel text-sm text-ink-muted">ตรงกันทั้งหมด</li>
              }
            </ul>
          } @else {
            <app-skeleton shape="rows" [count]="1" />
          }
        </section>
      }
    </div>
  `,
})
export class AdminBooksPageComponent {
  private readonly api = inject(AdminApi);

  readonly services = SERVICES.map((service) => ({
    ...service,
    differences: httpResource<readonly BookDifference[]>(
      () => `/api/v1/admin/books/${service.name}`,
    ),
  }));
  readonly warning = $localize`ใช้เมื่อตรวจสอบและแก้ที่ต้นเหตุแล้ว ปุ่มนี้ไม่เปลี่ยนเงินหรือสต็อก`;
  readonly confirmLabel = $localize`บันทึกว่าจัดการแล้ว`;
  readonly placeholder = $localize`ตรวจแล้วพบอะไร และแก้อย่างไร`;
  readonly busy = signal(false);
  readonly settlingId = signal('');
  /** How many checkouts are being compared, null before somebody asked for it. */
  readonly sent = signal<number | null>(null);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly date = formatDateTime;

  kind(name: string): string {
    return KINDS[name] ?? name;
  }

  reload(): void {
    this.services.forEach((service) => service.differences.reload());
  }

  check(): Promise<void> {
    return this.run(async () => this.sent.set((await this.api.checkBooks()).checkouts));
  }

  settle(service: string, difference: BookDifference, note: string): Promise<void> {
    return this.run(async () => {
      await this.api.settleBookDifference(service, difference.id, note);
      this.settlingId.set('');
      this.reload();
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
