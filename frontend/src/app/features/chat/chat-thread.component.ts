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
import { NotificationStore } from '../../core/notification.store';
import { formatDateTime } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { every } from './every';

const REFRESH_EVERY_MS = 4_000;
/** As many as the backend sends at once. */
const MESSAGES_AT_ONCE = 50;

/** One conversation. New messages appear within a few seconds, because it keeps asking for them. */
@Component({
  selector: 'app-chat-thread',
  host: { class: 'block' },
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="panel flex h-[calc(100dvh-20rem)] min-h-96 flex-col p-0 text-sm">
      <header class="flex items-center gap-3 border-b border-border-subtle px-4 py-3">
        <a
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
      </header>

      <div
        #scroller
        class="min-h-0 flex-1 space-y-3 overflow-y-auto px-4 py-3"
        role="log"
        tabindex="0"
        aria-label="ข้อความ"
      >
        @if (hasOlder()) {
          <button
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
                [class]="mine ? 'bg-brand-primary text-white' : 'bg-surface-canvas'"
              >
                @if (item.productName) {
                  <a
                    [routerLink]="['/products', item.productSlug]"
                    class="mb-1 block text-xs font-semibold underline"
                    >{{ item.productName }}</a
                  >
                }
                <span class="sr-only">{{ mine ? 'คุณ: ' : name() + ': ' }}</span>{{ item.text }}
              </div>
              <p class="mt-0.5 text-xs text-ink-muted" [class.text-right]="mine">
                {{ dateTime(item.sentAt) }}
                @if (item.id === lastReadByOther()) {
                  · อ่านแล้ว
                }
              </p>
            </div>
          </div>
        } @empty {
          <p class="text-center text-ink-muted" role="status">
            {{ loaded() ? 'ยังไม่มีข้อความ เริ่มทักได้เลย' : error() ? '' : 'กำลังโหลด…' }}
          </p>
        }
      </div>

      <div class="border-t border-border-subtle px-4 py-3">
        @if (error()) {
          <p class="mb-2 text-danger" role="alert">{{ error() }}</p>
        }
        @if (loaded() && !open()) {
          <p class="text-ink-muted">ร้านนี้ปิดให้บริการแล้ว ส่งข้อความไม่ได้</p>
        } @else {
          @if (product.hasValue()) {
            <p class="mb-2 flex items-center justify-between gap-2 text-xs text-ink-muted">
              <span class="min-w-0 truncate">ถามเกี่ยวกับ: {{ product.value().name }}</span>
              <button
                type="button"
                class="shrink-0 px-1 py-1 font-medium text-danger hover:underline"
                (click)="forgetProduct()"
              >
                ไม่แนบสินค้า
              </button>
            </p>
          }
          <form class="flex items-end gap-2" (submit)="$event.preventDefault(); send(text)">
            <textarea
              #text
              rows="2"
              maxlength="1000"
              required
              class="field-input min-w-0 flex-1 resize-none"
              aria-label="ข้อความถึง{{ isShop ? 'ลูกค้า' : 'ร้าน' }}"
              placeholder="พิมพ์ข้อความ"
              (keydown.enter)="sendOnEnter($event, text)"
            ></textarea>
            <app-shop-button type="submit" [disabled]="sending() || !loaded()">ส่ง</app-shop-button>
          </form>
        }
      </div>
    </section>
  `,
})
export class ChatThreadComponent {
  private readonly api = inject(ShopApi);
  private readonly notifications = inject(NotificationStore);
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
  /** Messages were written or read, so the list of conversations is out of date. */
  readonly changed = output();

  /** Of the shop for a customer, of the conversation for a shop. */
  readonly id = computed(() => this.params().get('id') ?? '');
  private readonly chat = computed(
    () => `/api/v1/${this.isShop ? 'seller/' : ''}conversations/${encodeURIComponent(this.id())}`,
  );
  readonly product = httpResource<ProductDetail>(() => {
    const id = this.query().get('product');
    return id && !this.isShop ? `/api/v1/products/${encodeURIComponent(id)}` : undefined;
  });

  readonly name = signal('');
  readonly open = signal(true);
  readonly loaded = signal(false);
  readonly messages = signal<readonly ChatMessage[]>([]);
  readonly hasOlder = signal(false);
  readonly sending = signal(false);
  readonly error = signal('');
  readonly dateTime = formatDateTime;
  private readonly otherReadId = signal(0);
  private asking = false;

  /** Below the newest own message that was read, as one mark says it for all before. */
  readonly lastReadByOther = computed(
    () =>
      this.messages()
        .filter((item) => item.fromShop === this.isShop && item.id <= this.otherReadId())
        .at(-1)?.id,
  );

  constructor() {
    effect(() => {
      this.chat();
      untracked(() => void this.start());
    });
    every(REFRESH_EVERY_MS, () => void this.refresh());
  }

  sendOnEnter(event: Event, text: HTMLTextAreaElement): void {
    const { shiftKey, isComposing } = event as KeyboardEvent;
    if (!shiftKey && !isComposing) {
      event.preventDefault();
      void this.send(text);
    }
  }

  async send(input: HTMLTextAreaElement): Promise<void> {
    const text = input.value.trim();
    if (!text || this.sending()) {
      return;
    }
    const chat = this.chat();
    this.sending.set(true);
    this.error.set('');
    try {
      await this.api.sendChatMessage(chat, text, this.product.value()?.id ?? null);
      input.value = '';
      this.forgetProduct();
      await this.load(chat);
      this.changed.emit();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.sending.set(false);
    }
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

  /** Failures are not shown: it tries again in a moment. */
  private async refresh(): Promise<void> {
    if (this.asking) {
      return;
    }
    this.asking = true;
    try {
      await this.load(this.chat());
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
