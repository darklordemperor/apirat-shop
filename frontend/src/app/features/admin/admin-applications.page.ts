import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { AdminSellerApplication, SellerApplicationStatus } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const PAGE_SIZE = 20;

@Component({
  selector: 'app-admin-applications-page',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-3">
      <select
        aria-label="สถานะใบสมัคร"
        i18n-aria-label
        class="field-select sm:w-56"
        (change)="filter($any($event.target).value)"
      >
        @for (option of statuses; track option.value) {
          <option [value]="option.value">{{ option.label }}</option>
        }
      </select>

      @if (error()) {
        <p class="text-sm text-danger" role="alert">{{ error() }}</p>
      }

      @if (applications.error()) {
        <p class="panel text-sm text-danger" role="alert">
          {{ message(applications.error()) }}
        </p>
      } @else if (applications.hasValue()) {
        @for (row of applications.value(); track row.application.id) {
          <article class="panel space-y-2 text-sm" data-testid="application">
            <h2 class="text-base font-bold">{{ row.application.shopName }}</h2>
            <p class="whitespace-pre-line text-ink-muted">{{ row.application.description }}</p>
            <p i18n>ผู้สมัคร: {{ row.username }} ({{ row.email }})</p>
            <p i18n>โทร: {{ row.application.phone }}</p>
            <p i18n>ที่อยู่รับสินค้า: {{ row.application.pickupAddress }}</p>
            @if (row.application.rejectionReason) {
              <p i18n class="text-danger">เหตุผลที่ปฏิเสธ: {{ row.application.rejectionReason }}</p>
            }
            @if (row.application.status === 'PENDING') {
              @if (rejectingId() === row.application.id) {
                <form
                  class="flex flex-wrap gap-2"
                  (submit)="$event.preventDefault(); reject(row.application.id, reason.value)"
                >
                  <input
                    #reason
                    class="field-input min-w-0 flex-1"
                    required
                    maxlength="500"
                    aria-label="เหตุผลที่ปฏิเสธ"
                    i18n-aria-label
                    placeholder="เหตุผลที่ปฏิเสธ (ผู้สมัครจะเห็นข้อความนี้)"
                    i18n-placeholder
                  />
                  <app-shop-button i18n type="submit" [disabled]="busy()"
                    >ยืนยันปฏิเสธ</app-shop-button
                  >
                  <app-shop-button i18n variant="secondary" (pressed)="rejectingId.set('')">
                    ยกเลิก
                  </app-shop-button>
                </form>
              } @else {
                <div class="flex gap-2 pt-1">
                  <app-shop-button i18n [disabled]="busy()" (pressed)="approve(row.application.id)">
                    อนุมัติ
                  </app-shop-button>
                  <app-shop-button
                    i18n
                    variant="secondary"
                    [disabled]="busy()"
                    (pressed)="rejectingId.set(row.application.id)"
                  >
                    ปฏิเสธ
                  </app-shop-button>
                </div>
              }
            }
          </article>
        } @empty {
          <p i18n class="panel text-center text-sm text-ink-muted">ไม่มีใบสมัครในสถานะนี้</p>
        }
        <div class="flex justify-center gap-3">
          @if (offset() > 0) {
            <app-shop-button i18n variant="secondary" (pressed)="offset.set(offset() - pageSize)">
              ก่อนหน้า
            </app-shop-button>
          }
          @if (applications.value().length === pageSize) {
            <app-shop-button i18n variant="secondary" (pressed)="offset.set(offset() + pageSize)">
              ถัดไป
            </app-shop-button>
          }
        </div>
      } @else {
        <app-skeleton shape="rows" [count]="3" />
      }
    </div>
  `,
})
export class AdminApplicationsPageComponent {
  private readonly api = inject(AdminApi);

  readonly statuses: readonly { value: SellerApplicationStatus; label: string }[] = [
    { value: 'PENDING', label: $localize`รอตรวจสอบ` },
    { value: 'APPROVED', label: $localize`อนุมัติแล้ว` },
    { value: 'REJECTED', label: $localize`ปฏิเสธแล้ว` },
  ];
  readonly pageSize = PAGE_SIZE;
  readonly status = signal<SellerApplicationStatus>('PENDING');
  readonly offset = signal(0);
  readonly applications = httpResource<readonly AdminSellerApplication[]>(() => ({
    url: '/api/v1/admin/seller-applications',
    params: { status: this.status(), limit: PAGE_SIZE, offset: this.offset() },
  }));
  readonly rejectingId = signal('');
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  filter(status: SellerApplicationStatus): void {
    this.status.set(status);
    this.offset.set(0);
  }

  approve(id: string): Promise<void> {
    return this.run(() => this.api.approveApplication(id));
  }

  reject(id: string, reason: string): Promise<void> {
    return this.run(() => this.api.rejectApplication(id, reason));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
      this.rejectingId.set('');
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.applications.reload();
    }
  }
}
