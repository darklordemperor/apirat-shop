import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Conversation, Page } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { LiveUpdates } from '../../core/live-updates';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { AutoReplyComponent } from './auto-reply.component';
import { ChatThreadComponent } from './chat-thread.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { every } from './every';

const REFRESH_EVERY_MS = 15_000;

/** The conversations of a customer or a shop. The open one is a child route, which takes the whole width on phones. */
@Component({
  selector: 'app-chat-page',
  imports: [
    AutoReplyComponent,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h1 class="mb-4 text-xl font-bold text-ink-primary">
      @if (isShop) {
        <ng-container i18n>แชตกับลูกค้า</ng-container>
      } @else {
        <ng-container i18n>แชตกับร้านค้า</ng-container>
      }
    </h1>
    @if (isShop && !threadOpen()) {
      <div class="mb-4">
        <button
          i18n
          type="button"
          class="py-1 text-sm font-medium text-brand-primary hover:underline"
          [attr.aria-expanded]="autoReply()"
          (click)="autoReply.set(!autoReply())"
        >
          ตั้งข้อความตอบอัตโนมัตินอกเวลาทำการ
        </button>
        @if (autoReply()) {
          <app-auto-reply class="panel mt-2 max-w-xl" />
        }
      </div>
    }
    <div class="grid gap-4 md:grid-cols-[18rem_minmax(0,1fr)]">
      <section
        aria-label="รายการแชต"
        i18n-aria-label
        [class]="threadOpen() ? 'hidden md:block' : ''"
      >
        @if (conversations.error()) {
          <p class="panel text-sm text-danger" role="alert">
            {{ message(conversations.error()) }}
          </p>
        } @else if (conversations.hasValue()) {
          <ul class="space-y-2">
            @for (item of conversations.value().items; track item.id) {
              <li>
                <a
                  [routerLink]="[
                    isShop ? '/seller/messages' : '/messages',
                    isShop ? item.id : item.shopId,
                  ]"
                  routerLinkActive="border-brand-primary"
                  ariaCurrentWhenActive="page"
                  class="panel block p-3 text-sm hover:border-brand-primary"
                  data-testid="conversation"
                >
                  <span class="flex items-baseline justify-between gap-2">
                    <span class="min-w-0 truncate font-semibold">{{ item.name }}</span>
                    @if (item.unread > 0) {
                      <span i18n class="discount shrink-0 text-xs">ใหม่ {{ item.unread }}</span>
                    }
                  </span>
                  <span class="mt-1 block truncate text-ink-muted">
                    @if (item.lastFromShop === isShop) {
                      <ng-container i18n>คุณ:&ngsp;</ng-container>
                    }
                    @if (item.lastText) {
                      {{ item.lastText }}
                    } @else {
                      <ng-container i18n>[รูปภาพ]</ng-container>
                    }
                  </span>
                  <span class="text-xs text-ink-muted">{{ dateTime(item.lastMessageAt) }}</span>
                </a>
              </li>
            } @empty {
              <li class="panel text-sm text-ink-muted">
                @if (isShop) {
                  <ng-container i18n>ยังไม่มีลูกค้าทักมา</ng-container>
                } @else {
                  <ng-container i18n
                    >ยังไม่มีแชต เริ่มได้จากปุ่ม "แชตกับร้าน" ในหน้าร้านหรือหน้าสินค้า</ng-container
                  >
                }
              </li>
            }
          </ul>
          @if (conversations.value().totalPages > 1) {
            <div class="mt-3 flex items-center justify-center gap-3 text-sm">
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="page() === 0"
                (pressed)="page.set(page() - 1)"
              >
                ก่อนหน้า
              </app-shop-button>
              <span>{{ page() + 1 }} / {{ conversations.value().totalPages }}</span>
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="page() + 1 >= conversations.value().totalPages"
                (pressed)="page.set(page() + 1)"
              >
                ถัดไป
              </app-shop-button>
            </div>
          }
        } @else {
          <app-skeleton shape="rows" [count]="4" />
        }
      </section>
      <div class="min-w-0">
        <router-outlet (activate)="opened($event)" (deactivate)="threadOpen.set(false)" />
        @if (!threadOpen()) {
          <p i18n class="panel hidden text-center text-sm text-ink-muted md:block">
            เลือกแชตเพื่ออ่านข้อความ
          </p>
        }
      </div>
    </div>
  `,
})
export class ChatPageComponent {
  readonly isShop = inject(ActivatedRoute).snapshot.data['side'] === 'shop';

  readonly page = signal(0);
  readonly threadOpen = signal(false);
  /** The settings of the automatic answer are open. */
  readonly autoReply = signal(false);
  readonly conversations = httpResource<Page<Conversation>>(() => ({
    url: this.isShop ? '/api/v1/seller/conversations' : '/api/v1/conversations',
    params: { page: this.page() },
  }));
  readonly message = problemMessage;
  readonly dateTime = formatDateTime;

  constructor() {
    const live = inject(LiveUpdates);
    every(REFRESH_EVERY_MS, () => {
      if (!live.connected()) {
        this.conversations.reload();
      }
    });
    live.listen((event) => {
      if (event?.kind !== 'notification') {
        this.conversations.reload();
      }
    });
  }

  opened(thread: ChatThreadComponent): void {
    this.threadOpen.set(true);
    thread.changed.subscribe(() => this.conversations.reload());
  }
}
