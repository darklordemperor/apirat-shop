import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { AdminAction, AdminActionKind, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

const ACTION_LABELS: Readonly<Record<AdminActionKind, string>> = {
  USER_BLOCKED: 'ระงับผู้ใช้',
  USER_UNBLOCKED: 'ยกเลิกระงับผู้ใช้',
  AUTHENTICATOR_REMOVED: 'ปิดการยืนยันสองขั้นของผู้ใช้',
  SELLER_APPROVED: 'อนุมัติร้านค้า',
  SELLER_REJECTED: 'ปฏิเสธใบสมัครร้านค้า',
  PRODUCT_BLOCKED: 'ระงับสินค้า',
  PRODUCT_UNBLOCKED: 'ยกเลิกระงับสินค้า',
  PRODUCT_DELETED: 'ลบสินค้า',
  MALL_APPROVED: 'อนุมัติเข้า Apirat Mall',
  MALL_REJECTED: 'ปฏิเสธใบสมัคร Apirat Mall',
  MALL_REVOKED: 'ถอนจาก Apirat Mall',
  CATEGORY_CREATED: 'เพิ่มหมวดหมู่',
  CATEGORY_RENAMED: 'เปลี่ยนชื่อหมวดหมู่',
  CATEGORY_DELETED: 'ลบหมวดหมู่',
  REVIEW_DELETED: 'ลบรีวิว',
  RETURN_ACCEPTED: 'ให้คืนสินค้า',
  RETURN_REJECTED: 'ไม่ให้คืนสินค้า',
};

type HistoryService = 'user-service' | 'catalog-service' | 'order-service';

@Component({
  selector: 'app-admin-actions-page',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <!-- Every service keeps the history of its own decisions -->
    <select
      aria-label="ประเภทของประวัติ"
      class="field-select mb-3 sm:w-64"
      (change)="show($any($event.target).value)"
    >
      <option value="user-service">ผู้ใช้และใบสมัครร้านค้า</option>
      <option value="catalog-service">สินค้า รีวิว หมวดหมู่ และ Apirat Mall</option>
      <option value="order-service">คำขอคืนสินค้า</option>
    </select>
    @if (actions.error()) {
      <p class="panel text-sm text-danger" role="alert">{{ message(actions.error()) }}</p>
    } @else if (actions.hasValue()) {
      <ul class="space-y-2">
        @for (entry of actions.value().items; track entry.id) {
          <li class="panel text-sm">
            <p>
              <span class="font-semibold">{{ labels[entry.action] }}</span>
              · {{ entry.targetName }}
            </p>
            @if (entry.reason) {
              <p class="break-words">เหตุผล: {{ entry.reason }}</p>
            }
            <p class="text-xs text-ink-muted">
              {{ dateTime(entry.at) }} · โดย {{ entry.adminName }}
            </p>
          </li>
        } @empty {
          <li class="panel text-center text-sm text-ink-muted">ยังไม่มีประวัติ</li>
        }
      </ul>
      @if (actions.value().totalPages > 1) {
        <div class="mt-3 flex items-center justify-center gap-3 text-sm">
          <app-shop-button
            variant="secondary"
            [disabled]="page() === 0"
            (pressed)="page.set(page() - 1)"
          >
            ก่อนหน้า
          </app-shop-button>
          <span>{{ page() + 1 }} / {{ actions.value().totalPages }}</span>
          <app-shop-button
            variant="secondary"
            [disabled]="page() + 1 >= actions.value().totalPages"
            (pressed)="page.set(page() + 1)"
          >
            ถัดไป
          </app-shop-button>
        </div>
      }
    } @else {
      <p class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
    }
  `,
})
export class AdminActionsPageComponent {
  readonly service = signal<HistoryService>('user-service');
  readonly page = signal(0);
  readonly actions = httpResource<Page<AdminAction>>(() => ({
    url: `/api/v1/admin/actions/${this.service()}`,
    params: { page: this.page() },
  }));
  readonly labels = ACTION_LABELS;
  readonly message = problemMessage;
  readonly dateTime = formatDateTime;

  show(service: HistoryService): void {
    this.service.set(service);
    this.page.set(0);
  }
}
