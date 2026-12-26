import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import {
  AdminMallApplication,
  MallApplication,
  MallApplicationStatus,
} from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { AdminApi } from '../../core/api/admin-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const PAGE_SIZE = 20;

@Component({
  selector: 'app-admin-mall-page',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-3">
      <select
        aria-label="สถานะใบสมัคร Mall"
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
          <article class="panel space-y-2 text-sm" data-testid="mall-request">
            <h2 class="text-base font-bold">{{ row.shopName }}</h2>
            <p class="whitespace-pre-line text-ink-muted">{{ row.shopDescription }}</p>
            <p i18n class="whitespace-pre-line">เหตุผลที่สมัคร: {{ row.application.statement }}</p>
            @if (row.application.decisionReason) {
              <p i18n class="text-danger">เหตุผลของผู้ดูแลระบบ: {{ row.application.decisionReason }}</p>
            }
            @if (refusingId() === row.application.id) {
              <form
                class="flex flex-wrap gap-2"
                (submit)="$event.preventDefault(); refuse(row.application, reason.value)"
              >
                <input
                  #reason
                  class="field-input min-w-0 flex-1"
                  required
                  maxlength="500"
                  aria-label="เหตุผล"
                  i18n-aria-label
                  placeholder="เหตุผล (ผู้ขายจะเห็นข้อความนี้)"
                  i18n-placeholder
                />
                <app-shop-button type="submit" [disabled]="busy()">
                  @if (row.application.status === 'PENDING') {
                    <ng-container i18n>ยืนยันปฏิเสธ</ng-container>
                  } @else {
                    <ng-container i18n>ยืนยันถอนร้าน</ng-container>
                  }
                </app-shop-button>
                <app-shop-button i18n variant="secondary" (pressed)="refusingId.set('')">
                  ยกเลิก
                </app-shop-button>
              </form>
            } @else if (row.application.status === 'PENDING') {
              <div class="flex gap-2 pt-1">
                <app-shop-button i18n [disabled]="busy()" (pressed)="approve(row.application.id)">
                  อนุมัติ
                </app-shop-button>
                <app-shop-button
                  i18n
                  variant="secondary"
                  [disabled]="busy()"
                  (pressed)="refusingId.set(row.application.id)"
                >
                  ปฏิเสธ
                </app-shop-button>
              </div>
            } @else if (row.application.status === 'APPROVED') {
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="busy()"
                (pressed)="refusingId.set(row.application.id)"
              >
                ถอนออกจาก Mall
              </app-shop-button>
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
export class AdminMallPageComponent {
  private readonly api = inject(AdminApi);

  readonly statuses: readonly { value: MallApplicationStatus; label: string }[] = [
    { value: 'PENDING', label: $localize`รอตรวจสอบ` },
    { value: 'APPROVED', label: $localize`อยู่ใน Mall` },
    { value: 'REJECTED', label: $localize`ปฏิเสธแล้ว` },
    { value: 'REVOKED', label: $localize`ถูกถอนแล้ว` },
  ];
  readonly pageSize = PAGE_SIZE;
  readonly status = signal<MallApplicationStatus>('PENDING');
  readonly offset = signal(0);
  readonly applications = httpResource<readonly AdminMallApplication[]>(() => ({
    url: '/api/v1/admin/mall-applications',
    params: { status: this.status(), limit: PAGE_SIZE, offset: this.offset() },
  }));
  /** The application whose reason is being typed. */
  readonly refusingId = signal('');
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;

  filter(status: MallApplicationStatus): void {
    this.status.set(status);
    this.offset.set(0);
    this.refusingId.set('');
  }

  approve(id: string): Promise<void> {
    return this.run(() => this.api.approveMallApplication(id));
  }

  /** Rejects a pending application, or takes an approved shop out of Mall. */
  refuse(application: MallApplication, reason: string): Promise<void> {
    const decision = application.status === 'PENDING' ? 'reject' : 'revoke';
    return this.run(() => this.api.refuseMallApplication(application.id, decision, reason));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
      this.refusingId.set('');
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.applications.reload();
    }
  }
}
