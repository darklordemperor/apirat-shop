import { httpResource } from '@angular/common/http';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ChatMessage, ProductDetail } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { LiveUpdates } from '../../core/live-updates';
import { NotificationStore } from '../../core/notification.store';
import { ReasonFormComponent } from '../admin/reason-form.component';
import { formatDateTime } from '../../shared/format-date-time';
import { shrinkPicture } from '../../shared/shrink-picture';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { every } from './every';
import { QuickRepliesComponent } from './quick-replies.component';

const REFRESH_EVERY_MS = 4_000;
/** As many as the backend sends at once. */
const MESSAGES_AT_ONCE = 50;
/** Of a picture, in pixels: enough to read a label, and always below the limit of 1 MB. */
const LONGEST_SIDE = 1280;

/** One conversation. New messages appear at once, or within a few seconds without live updates. */
@Component({
  selector: 'app-chat-thread',
  host: { class: 'block' },
  imports: [
    QuickRepliesComponent,
    ReasonFormComponent,
    RouterLink,
    ShopButtonComponent,
    SkeletonComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="panel flex h-[calc(100dvh-20rem)] min-h-96 flex-col p-0 text-sm">
      <header class="flex items-center gap-3 border-b border-border-subtle px-4 py-3">
        <a
          i18n
          [routerLink]="isShop ? '/seller/messages' : '/messages'"
          class="font-semibold text-brand-primary hover:underline md:hidden"
        >
          ← แชต
        </a>
        <h2 class="min-w-0 truncate font-bold">
          @if (isShop) {
            {{ name() }}
          } @else {
            <a [routerLink]="['/shops', id()]" class="hover:underline">{{ name() }}</a>
          }
        </h2>
        @if (reported()) {
          <p i18n class="ml-auto shrink-0 text-xs text-ink-muted">รายงานแล้ว รอผู้ดูแลระบบ</p>
        } @else if (canReport() && !reporting()) {
          <button
            i18n
            type="button"
            class="ml-auto shrink-0 py-1 text-xs text-ink-muted hover:text-danger hover:underline"
            (click)="reporting.set(true)"
          >
            รายงานแชต
          </button>
        }
      </header>
      @if (reporting()) {
        <app-reason-form
          class="border-b border-border-subtle px-4 py-3"
          [warning]="reportWarning"
          [confirmLabel]="reportLabel"
          [placeholder]="reportPlaceholder"
          [busy]="sending()"
          (confirmed)="report($event)"
          (cancelled)="reporting.set(false)"
        />
      }

      <div
        #scroller
        class="min-h-0 flex-1 space-y-3 overflow-y-auto px-4 py-3"
        role="log"
        tabindex="0"
        aria-label="ข้อความ"
        i18n-aria-label
      >
        @if (hasOlder()) {
          <button
            i18n
            type="button"
            class="mx-auto block py-1 font-medium text-brand-primary hover:underline"
            (click)="loadOlder()"
          >
            ดูข้อความก่อนหน้า
          </button>
        }
        @for (item of messages(); track item.id) {
          @let mine = item.fromShop === isShop;
          <div class="flex" [class.justify-end]="mine" data-testid="chat-message">
            <div class="max-w-[85%]">
              <div
                class="rounded-2xl px-3 py-2 break-words whitespace-pre-line"
                [class]="mine ? 'bg-brand-fill text-white' : 'bg-surface-canvas'"
              >
                @if (item.productName) {
                  <a
                    [routerLink]="['/products', item.productSlug]"
                    class="mb-1 block text-xs font-semibold underline"
                    >{{ item.productName }}</a
                  >
                }
                <span class="sr-only">
                  @if (mine) {
                    <ng-container i18n>คุณ:&ngsp;</ng-container>
                  } @else {
                    {{ name() + ': ' }}
                  }</span
                >{{ item.text }}
                @if (item.pictureId) {
                  <a [href]="pictureUrl(item.pictureId)" target="_blank" class="block">
                    <img
                      [src]="pictureUrl(item.pictureId)"
                      alt="รูปภาพ เปิดดูขนาดเต็ม"
                      i18n-alt
                      class="h-48 max-w-full rounded-lg object-contain"
                    />
                  </a>
                }
              </div>
              <p class="mt-0.5 text-xs text-ink-muted" [class.text-right]="mine">
                {{ dateTime(item.sentAt) }}
                @if (item.automatic) {
                  <ng-container i18n>· ตอบอัตโนมัติ</ng-container>
                }
                @if (item.id === lastReadByOther()) {
                  <ng-container i18n>· อ่านแล้ว</ng-container>
                }
              </p>
            </div>
          </div>
        } @empty {
          @if (loaded()) {
            <p i18n class="text-center text-ink-muted" role="status">ยังไม่มีข้อความ เริ่มทักได้เลย</p>
          } @else if (!error()) {
            <app-skeleton shape="messages" [count]="4" />
          }
        }
      </div>

      <div class="border-t border-border-subtle px-4 py-3">
        @if (error()) {
          <p class="mb-2 text-danger" role="alert">{{ error() }}</p>
        }
        @if (loaded() && !open()) {
          @if (closedByAdmin()) {
            <p i18n class="text-ink-muted">ผู้ดูแลระบบปิดแชตนี้แล้ว ส่งข้อความไม่ได้</p>
          } @else {
            <p i18n class="text-ink-muted">ร้านนี้ปิดให้บริการแล้ว ส่งข้อความไม่ได้</p>
          }
        } @else {
          @if (product.hasValue()) {
            <p class="mb-2 flex items-center justify-between gap-2 text-xs text-ink-muted">
              <span i18n class="min-w-0 truncate">ถามเกี่ยวกับ: {{ product.value().name }}</span>
              <button
                i18n
                type="button"
                class="shrink-0 px-1 py-1 font-medium text-danger hover:underline"
                (click)="forgetProduct()"
              >
                ไม่แนบสินค้า
              </button>
            </p>
          }
          @if (isShop) {
            @if (quick()) {
              <app-quick-replies class="mb-2" (chosen)="useReply($event, text)" />
            }
            <button
              type="button"
              class="mb-2 py-1 text-xs font-medium text-brand-primary hover:underline"
              [attr.aria-expanded]="quick()"
              (click)="quick.set(!quick())"
            >
              @if (quick()) {
                <ng-container i18n>ปิดข้อความตอบด่วน</ng-container>
              } @else {
                <ng-container i18n>ข้อความตอบด่วน</ng-container>
              }
            </button>
          }
          <form class="flex items-end gap-2" (submit)="$event.preventDefault(); send(text)">
            <textarea
              #text
              rows="2"
              maxlength="1000"
              required
              class="field-input min-w-0 flex-1 resize-none"
              [attr.aria-label]="fieldLabel"
              placeholder="พิมพ์ข้อความ"
              i18n-placeholder
              (keydown.enter)="sendOnEnter($event, text)"
            ></textarea>
            <label
              class="cursor-pointer rounded-xl border border-border-subtle bg-surface-card px-3 py-2 font-medium focus-within:outline-2 focus-within:outline-brand-primary hover:border-brand-primary"
            >
              <ng-container i18n>รูป </ng-container>
              <input
                #picture
                type="file"
                accept="image/*"
                class="sr-only"
                aria-label="ส่งรูปภาพ"
                i18n-aria-label
                [disabled]="sending() || !loaded()"
                (change)="sendPicture(picture)"
              />
            </label>
            <app-shop-button i18n type="submit" [disabled]="sending() || !loaded()"
              >ส่ง</app-shop-button
            >
          </form>
        }
      </div>
    </section>
  `,
})
export class ChatThreadComponent {
  private readonly api = inject(ShopApi);
  private readonly notifications = inject(NotificationStore);
  private readonly live = inject(LiveUpdates);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly scroller = viewChild.required<ElementRef<HTMLElement>>('scroller');
  private readonly params = toSignal(this.route.paramMap, {
    initialValue: this.route.snapshot.paramMap,
  });
  private readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });

  readonly isShop = this.route.snapshot.data['side'] === 'shop';
  readonly fieldLabel = this.isShop ? $localize`ข้อความถึงลูกค้า` : $localize`ข้อความถึงร้าน`;
  /** Messages were written or read, so the list of conversations is out of date. */
  readonly changed = output();

  /** Of the shop for a customer, of the conversation for a shop. */
  readonly id = computed(() => this.params().get('id') ?? '');
  private readonly chat = computed(
    () =>
      `${this.isShop ? '/api/v1/seller/conversations' : '/api/v1/conversations'}/${encodeURIComponent(this.id())}`,
  );
  readonly product = httpResource<ProductDetail>(() => {
    const id = this.query().get('product');
    return id && !this.isShop ? `/api/v1/products/${encodeURIComponent(id)}` : undefined;
  });

  readonly name = signal('');
  readonly open = signal(true);
  readonly closedByAdmin = signal(false);
  readonly reported = signal(false);
  readonly reporting = signal(false);
  readonly reportWarning = $localize`ผู้ดูแลระบบจะอ่านข้อความและรูปทั้งหมดในแชตนี้จนถึงตอนนี้ อีกฝ่ายจะไม่รู้ว่าคุณรายงาน`;
  readonly reportLabel = $localize`ส่งรายงาน`;
  readonly reportPlaceholder = $localize`เกิดอะไรขึ้น`;
  /** The saved answers of the shop are open. */
  readonly quick = signal(false);
  readonly loaded = signal(false);
  readonly messages = signal<readonly ChatMessage[]>([]);
  readonly hasOlder = signal(false);
  readonly sending = signal(false);
  readonly error = signal('');
  readonly dateTime = formatDateTime;
  private readonly otherReadId = signal(0);
  private asking = false;
  private askAgain = false;

  /** Below the newest own message that was read, as one mark says it for all before. */
  readonly lastReadByOther = computed(
    () =>
      this.messages()
        .filter((item) => item.fromShop === this.isShop && item.id <= this.otherReadId())
        .at(-1)?.id,
  );

  /** The other side wrote something, and it can still go on. */
  readonly canReport = computed(
    () => !this.closedByAdmin() && this.messages().some((item) => item.fromShop !== this.isShop),
  );

  constructor() {
    effect(() => {
      this.chat();
      untracked(() => void this.start());
    });
    every(REFRESH_EVERY_MS, () => {
      if (!this.live.connected()) {
        void this.refresh();
      }
    });
    this.live.listen((event) => {
      if (
        event === null ||
        (event.kind === 'chat' && this.id() === (this.isShop ? event.conversationId : event.shopId))
      ) {
        void this.refresh();
      }
    });
  }

  sendOnEnter(event: Event, text: HTMLTextAreaElement): void {
    const { shiftKey, isComposing } = event as KeyboardEvent;
    if (!shiftKey && !isComposing) {
      event.preventDefault();
      void this.send(text);
    }
  }

  /** Not sent yet, so that the shop can still change it. */
  useReply(reply: string, input: HTMLTextAreaElement): void {
    input.value = [input.value.trim(), reply].filter(Boolean).join('\n');
    this.quick.set(false);
    input.focus();
  }

  async send(input: HTMLTextAreaElement): Promise<void> {
    const text = input.value.trim();
    if (!text || this.sending()) {
      return;
    }
    await this.sendNow(async (chat) => {
      await this.api.sendChatMessage(chat, text, this.product.value()?.id ?? null);
      input.value = '';
      this.forgetProduct();
    });
  }

  async sendPicture(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    let picture: Blob;
    try {
      picture = await shrinkPicture(file, LONGEST_SIDE);
    } catch {
      this.error.set($localize`เปิดไฟล์นี้ไม่ได้ กรุณาเลือกรูปอื่น`);
      return;
    }
    await this.sendNow((chat) => this.api.sendChatPicture(chat, picture));
  }

  async report(reason: string): Promise<void> {
    await this.sendNow((chat) => this.api.reportChat(chat, reason));
    this.reporting.set(false);
  }

  pictureUrl(id: string): string {
    return `${this.chat()}/pictures/${id}`;
  }

  async loadOlder(): Promise<void> {
    const chat = this.chat();
    try {
      const older = (await this.api.chatMessages(chat, { before: this.messages()[0].id })).messages;
      if (chat === this.chat()) {
        this.messages.update((known) => [
          ...older.filter((item) => item.id < known[0].id),
          ...known,
        ]);
        this.hasOlder.set(older.length === MESSAGES_AT_ONCE);
      }
    } catch (error) {
      this.error.set(problemMessage(error));
    }
  }

  forgetProduct(): void {
    if (this.query().has('product')) {
      void this.router.navigate([], { relativeTo: this.route, queryParams: {}, replaceUrl: true });
    }
  }

  private async start(): Promise<void> {
    this.name.set('');
    this.open.set(true);
    this.closedByAdmin.set(false);
    this.reported.set(false);
    this.reporting.set(false);
    this.loaded.set(false);
    this.messages.set([]);
    this.hasOlder.set(false);
    this.error.set('');
    this.otherReadId.set(0);
    const chat = this.chat();
    try {
      await this.load(chat);
    } catch (error) {
      if (chat === this.chat()) {
        this.error.set(problemMessage(error));
      }
    }
  }

  private async sendNow(request: (chat: string) => Promise<unknown>): Promise<void> {
    const chat = this.chat();
    this.sending.set(true);
    this.error.set('');
    try {
      await request(chat);
      await this.load(chat);
      this.changed.emit();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.sending.set(false);
    }
  }

  /** Failures are not shown: it tries again in a moment. */
  private async refresh(): Promise<void> {
    if (this.asking) {
      this.askAgain = true;
      return;
    }
    this.asking = true;
    try {
      do {
        this.askAgain = false;
        await this.load(this.chat());
      } while (this.askAgain);
    } catch {
      // See above
    } finally {
      this.asking = false;
    }
  }

  private async load(chat: string): Promise<void> {
    const newestKnown = this.messages().at(-1)?.id;
    const thread = await this.api.chatMessages(
      chat,
      newestKnown === undefined ? {} : { after: newestKnown },
    );
    if (chat !== this.chat()) {
      return;
    }
    if (newestKnown === undefined && this.messages().length === 0) {
      this.hasOlder.set(thread.messages.length === MESSAGES_AT_ONCE);
    }
    this.name.set(thread.name);
    this.open.set(thread.open);
    this.closedByAdmin.set(thread.closedByAdmin);
    this.reported.set(thread.reported);
    this.otherReadId.set(thread.otherReadId);
    this.loaded.set(true);
    // Two requests can bring the same messages
    const newest = this.messages().at(-1)?.id ?? 0;
    const added = thread.messages.filter((item) => item.id > newest);
    if (added.length > 0) {
      this.messages.update((known) => [...known, ...added]);
      this.scrollDown();
      if (added.some((item) => item.fromShop !== this.isShop)) {
        await this.api.markChatRead(chat, added.at(-1)!.id);
        this.notifications.refresh();
        this.changed.emit();
      }
    }
  }

  private scrollDown(): void {
    afterNextRender(
      () => {
        const element = this.scroller().nativeElement;
        element.scrollTop = element.scrollHeight;
      },
      { injector: this.injector },
    );
  }
}
