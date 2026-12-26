import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { AdminAction, AdminActionKind, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';

const ACTION_LABELS: Readonly<Record<AdminActionKind, string>> = {
  USER_BLOCKED: $localize`ระงับผู้ใช้`,
  USER_UNBLOCKED: $localize`ยกเลิกระงับผู้ใช้`,
  AUTHENTICATOR_REMOVED: $localize`ปิดการยืนยันสองขั้นของผู้ใช้`,
  SELLER_APPROVED: $localize`อนุมัติร้านค้า`,
  SELLER_REJECTED: $localize`ปฏิเสธใบสมัครร้านค้า`,
  PRODUCT_BLOCKED: $localize`ระงับสินค้า`,
  PRODUCT_UNBLOCKED: $localize`ยกเลิกระงับสินค้า`,
  PRODUCT_DELETED: $localize`ลบสินค้า`,
  MALL_APPROVED: $localize`อนุมัติเข้า Apirat Mall`,
  MALL_REJECTED: $localize`ปฏิเสธใบสมัคร Apirat Mall`,
  MALL_REVOKED: $localize`ถอนจาก Apirat Mall`,
  CATEGORY_CREATED: $localize`เพิ่มหมวดหมู่`,
  CATEGORY_RENAMED: $localize`เปลี่ยนชื่อหมวดหมู่`,
  CATEGORY_MOVED: $localize`ย้ายหมวดหมู่`,
  CATEGORY_DELETED: $localize`ลบหมวดหมู่`,
  BANNER_CREATED: $localize`เพิ่มแบนเนอร์`,
  BANNER_CHANGED: $localize`แก้ไขแบนเนอร์`,
  BANNER_DELETED: $localize`ลบแบนเนอร์`,
  SYNONYMS_SAVED: $localize`บันทึกคำพ้อง`,
  SYNONYMS_DELETED: $localize`ลบคำพ้อง`,
  REVIEW_DELETED: $localize`ลบรีวิว`,
  QUESTION_DELETED: $localize`ลบคำถาม`,
  CHAT_CLOSED: $localize`ปิดแชต`,
  CHAT_REPORT_DISMISSED: $localize`ยกคำรายงานแชต`,
  CONTENT_REPORT_DISMISSED: $localize`ยกคำรายงานสินค้า รีวิว หรือคำถาม`,
  RETURN_ACCEPTED: $localize`ให้คืนสินค้า`,
  RETURN_REJECTED: $localize`ไม่ให้คืนสินค้า`,
};

type HistoryService = 'user-service' | 'catalog-service' | 'order-service';

@Component({
  selector: 'app-admin-actions-page',
  imports: [ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <!-- Every service keeps the history of its own decisions -->
    <select
      aria-label="ประเภทของประวัติ"
      i18n-aria-label
      class="field-select mb-3 sm:w-64"
      (change)="show($any($event.target).value)"
    >
      <option i18n value="user-service">ผู้ใช้และใบสมัครร้านค้า</option>
      <option i18n value="catalog-service">
        สินค้า รีวิว คำถาม แชต หมวดหมู่ แบนเนอร์ คำพ้อง และ Apirat Mall
      </option>
      <option i18n value="order-service">คำขอคืนสินค้า</option>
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
              <p i18n class="break-words">เหตุผล: {{ entry.reason }}</p>
            }
            <p i18n class="text-xs text-ink-muted">
              {{ dateTime(entry.at) }} · โดย {{ entry.adminName }}
            </p>
          </li>
        } @empty {
          <li i18n class="panel text-center text-sm text-ink-muted">ยังไม่มีประวัติ</li>
        }
      </ul>
      @if (actions.value().totalPages > 1) {
        <div class="mt-3 flex items-center justify-center gap-3 text-sm">
          <app-shop-button
            i18n
            variant="secondary"
            [disabled]="page() === 0"
            (pressed)="page.set(page() - 1)"
          >
            ก่อนหน้า
          </app-shop-button>
          <span>{{ page() + 1 }} / {{ actions.value().totalPages }}</span>
          <app-shop-button
            i18n
            variant="secondary"
            [disabled]="page() + 1 >= actions.value().totalPages"
            (pressed)="page.set(page() + 1)"
          >
            ถัดไป
          </app-shop-button>
        </div>
      }
    } @else {
      <app-skeleton shape="rows" [count]="6" />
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
