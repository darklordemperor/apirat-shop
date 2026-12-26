import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ManagedBanner } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin-api';
import { problemMessage } from '../../core/api/problem';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { BannerFormComponent } from './banner-form.component';

@Component({
  selector: 'app-admin-banners-page',
  imports: [BannerFormComponent, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-3 text-sm">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <p i18n class="min-w-0 flex-1 basis-60 text-ink-muted">
          แสดงบนสุดของหน้าแรก ไม่เกิน 6 รูป รูปที่เริ่มแสดงล่าสุดอยู่ก่อน
        </p>
        @if (editing() !== 'new') {
          <app-shop-button i18n (pressed)="editing.set('new')">เพิ่มแบนเนอร์</app-shop-button>
        }
      </div>
      @if (editing() === 'new') {
        <app-banner-form class="panel" [banner]="null" (finished)="close()" />
      }
      @if (error()) {
        <p class="text-danger" role="alert">{{ error() }}</p>
      }
      @if (banners.error()) {
        <p class="panel text-danger" role="alert">{{ message(banners.error()) }}</p>
      } @else if (banners.hasValue()) {
        <ul class="space-y-3">
          @for (banner of banners.value(); track banner.id) {
            <li class="panel space-y-3" data-testid="banner">
              @if (editing() === banner.id) {
                <app-banner-form [banner]="banner" (finished)="close()" />
              } @else {
                <div class="flex flex-wrap items-center gap-4">
                  @if (banner.imageUrl) {
                    <img
                      class="aspect-3/1 w-60 rounded-xl bg-surface-canvas object-cover"
                      width="1500"
                      height="500"
                      alt=""
                      [src]="banner.imageUrl"
                    />
                  }
                  <div class="min-w-0 flex-1 basis-60">
                    <p class="font-semibold">
                      {{ banner.title }}
                      <span class="font-normal text-ink-muted">· {{ stateOf(banner) }}</span>
                    </p>
                    <p class="font-mono text-xs break-all text-ink-muted">{{ banner.link }}</p>
                    <p class="text-xs text-ink-muted">
                      @if (banner.endsAt; as end) {
                        <ng-container i18n
                          >{{ dateTime(banner.startsAt) }} ถึง {{ dateTime(end) }}</ng-container
                        >
                      } @else {
                        <ng-container i18n
                          >ตั้งแต่ {{ dateTime(banner.startsAt) }} ไม่มีวันสิ้นสุด</ng-container
                        >
                      }
                    </p>
                  </div>
                  <div class="flex gap-4 font-medium text-brand-primary">
                    <button
                      i18n
                      type="button"
                      class="py-1 hover:underline"
                      ariaLabel="แก้ไข {{ banner.title }}"
                      i18n-ariaLabel
                      (click)="editing.set(banner.id)"
                    >
                      แก้ไข
                    </button>
                    <button
                      i18n
                      type="button"
                      class="py-1 text-danger hover:underline"
                      ariaLabel="ลบ {{ banner.title }}"
                      i18n-ariaLabel
                      (click)="deleting.set(banner.id)"
                    >
                      ลบ
                    </button>
                  </div>
                </div>
                @if (deleting() === banner.id) {
                  <div class="flex flex-wrap items-center gap-2">
                    <p i18n>ลบแบนเนอร์นี้และรูปของมัน?</p>
                    <app-shop-button i18n [disabled]="busy()" (pressed)="remove(banner.id)"
                      >ยืนยันลบ</app-shop-button
                    >
                    <app-shop-button i18n variant="secondary" (pressed)="deleting.set('')"
                      >ยกเลิก</app-shop-button
                    >
                  </div>
                }
              }
            </li>
          } @empty {
            <li i18n class="panel text-center text-ink-muted">
              ยังไม่มีแบนเนอร์ หน้าแรกแสดงข้อความต้อนรับแทน
            </li>
          }
        </ul>
      } @else {
        <app-skeleton shape="rows" [count]="3" />
      }
    </div>
  `,
})
export class AdminBannersPageComponent {
  private readonly api = inject(AdminApi);

  readonly banners = httpResource<readonly ManagedBanner[]>(() => '/api/v1/admin/banners');
  /** The id of the banner whose form is open, 'new', or nothing. */
  readonly editing = signal('');
  readonly deleting = signal('');
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = problemMessage;
  readonly dateTime = formatDateTime;

  stateOf({ imageUrl, startsAt, endsAt }: ManagedBanner): string {
    const now = Date.now();
    if (endsAt && Date.parse(endsAt) <= now) {
      return $localize`สิ้นสุดแล้ว`;
    }
    if (!imageUrl) {
      return $localize`ยังไม่มีรูป จึงยังไม่แสดง`;
    }
    return Date.parse(startsAt) > now ? $localize`รอเวลาแสดง` : $localize`กำลังแสดง`;
  }

  close(): void {
    this.editing.set('');
    this.banners.reload();
  }

  async remove(id: string): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.deleteBanner(id);
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.deleting.set('');
      this.banners.reload();
    }
  }
}
