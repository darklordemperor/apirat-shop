import { HttpErrorResponse, httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { Page, PaymentOutcome, Wallet, WalletEntry } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatDateTime } from '../../shared/format-date-time';
import { formatPrice } from '../../shared/format-price';
import { OnlyCharactersDirective } from '../../shared/ui/only-characters.directive';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

const ENTRY_LABELS: Readonly<Record<WalletEntry['kind'], string>> = {
  TOP_UP: $localize`เติมเงิน`,
  FORFEITED: $localize`สละเงินเมื่อลบบัญชี`,
  PAYMENT: $localize`ชำระเงิน`,
  REFUND: $localize`เงินคืน`,
  SALE: $localize`รายได้จากคำสั่งซื้อ`,
  WITHDRAWAL: $localize`ถอนเงิน`,
};

/** Balance, one kind of transfer and the history of a wallet: the money of a customer or the earnings of a seller. */
@Component({
  selector: 'app-wallet-panel',
  imports: [OnlyCharactersDirective, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="space-y-4">
      <div class="panel" data-testid="wallet-balance">
        <h2 class="text-sm text-ink-muted">{{ balanceLabel() }}</h2>
        @if (wallet.hasValue()) {
          <p class="text-3xl font-bold text-brand-primary">{{ price(wallet.value().balance) }}</p>
        } @else if (wallet.error()) {
          <p class="text-sm text-danger" role="alert">{{ message(wallet.error()) }}</p>
        } @else {
          <p i18n class="text-sm text-ink-muted" role="status">กำลังโหลด…</p>
        }

        <form
          class="mt-4 flex flex-wrap items-end gap-3 border-t border-border-subtle pt-4"
          (submit)="$event.preventDefault(); transfer(amount.valueAsNumber, $any(outcome.value))"
        >
          <label class="text-sm font-medium">
            <ng-container i18n>จำนวนเงิน (บาท) </ng-container>
            <input
              #amount
              appOnly="decimal"
              class="field-input mt-1"
              type="number"
              min="1"
              [attr.max]="max() ?? null"
              step="0.01"
              required
            />
          </label>
          <label class="text-sm font-medium">
            <ng-container i18n>คำตอบของธนาคารจำลอง </ng-container>
            <select #outcome class="field-select mt-1">
              <option i18n value="SUCCESS">สำเร็จ</option>
              <option i18n value="FAILURE">ถูกปฏิเสธ</option>
              <option i18n value="TIMEOUT">ไม่ตอบกลับ</option>
            </select>
          </label>
          <app-shop-button type="submit" [disabled]="busy()">{{ action() }}</app-shop-button>
        </form>
        <p i18n class="mt-3 text-xs text-ink-muted">เงินจำลองสำหรับทดสอบ ไม่มีการใช้เงินจริง</p>
        @if (notice()) {
          <p class="mt-2 text-sm font-medium text-brand-primary" role="status">{{ notice() }}</p>
        }
        @if (error()) {
          <p class="mt-2 text-sm text-danger" role="alert">{{ error() }}</p>
        }
      </div>

      <div class="panel">
        <h2 i18n class="font-bold">รายการเดินบัญชี</h2>
        @if (entries.hasValue()) {
          <ul class="mt-2 divide-y divide-border-subtle text-sm">
            @for (entry of entries.value().items; track $index) {
              <li class="flex justify-between gap-4 py-3" data-testid="wallet-entry">
                <div>
                  <p class="font-medium">
                    {{ labels[entry.kind] }}
                    @if (entry.kind === 'SALE') {
                      <span class="text-ink-muted">#{{ orderNumber(entry.referenceId) }}</span>
                    }
                  </p>
                  <p class="text-xs text-ink-muted">{{ dateTime(entry.createdAt) }}</p>
                  @if (entry.commission !== null) {
                    <p i18n class="text-xs text-ink-muted">
                      หักค่าธรรมเนียมแล้ว {{ price(entry.commission) }}
                    </p>
                  }
                </div>
                <div class="text-right">
                  <p class="font-semibold">
                    {{ entry.amount > 0 ? '+' : '−'
                    }}{{ price(entry.amount > 0 ? entry.amount : -entry.amount) }}
                  </p>
                  <p i18n class="text-xs text-ink-muted">คงเหลือ {{ price(entry.balanceAfter) }}</p>
                </div>
              </li>
            } @empty {
              <li i18n class="py-3 text-ink-muted">ยังไม่มีรายการ</li>
            }
          </ul>
          @if (entries.value().totalPages > 1) {
            <div class="mt-3 flex items-center justify-center gap-3 text-sm">
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="page() === 0"
                (pressed)="page.set(page() - 1)"
              >
                ก่อนหน้า
              </app-shop-button>
              <span>{{ page() + 1 }} / {{ entries.value().totalPages }}</span>
              <app-shop-button
                i18n
                variant="secondary"
                [disabled]="page() + 1 >= entries.value().totalPages"
                (pressed)="page.set(page() + 1)"
              >
                ถัดไป
              </app-shop-button>
            </div>
          }
        } @else if (entries.error()) {
          <p class="mt-2 text-sm text-danger" role="alert">{{ message(entries.error()) }}</p>
        } @else {
          <p i18n class="mt-2 text-sm text-ink-muted" role="status">กำลังโหลด…</p>
        }
      </div>
    </div>
  `,
})
export class WalletPanelComponent {
  private readonly api = inject(ShopApi);

  /** Whose wallet: `/api/v1/wallet` or `/api/v1/seller/wallet`. */
  readonly url = input.required<string>();
  readonly transferPath = input.required<'top-ups' | 'withdrawals'>();
  readonly balanceLabel = input.required<string>();
  readonly action = input.required<string>();
  readonly max = input<number>();

  readonly page = signal(0);
  readonly wallet = httpResource<Wallet>(() => this.url());
  readonly entries = httpResource<Page<WalletEntry>>(() => ({
    url: `${this.url()}/entries`,
    params: { page: this.page() },
  }));
  readonly busy = signal(false);
  readonly notice = signal('');
  readonly error = signal('');
  /** The transfer whose answer got lost, if any. Asking for it again must not make it twice. */
  private unanswered: { readonly request: string; readonly key: string } | null = null;

  readonly labels = ENTRY_LABELS;
  readonly price = formatPrice;
  readonly dateTime = formatDateTime;
  readonly message = problemMessage;

  orderNumber(id: string): string {
    return id.slice(0, 8).toUpperCase();
  }

  async transfer(amount: number, outcome: PaymentOutcome): Promise<void> {
    this.busy.set(true);
    this.notice.set('');
    this.error.set('');
    const request = `${amount} ${outcome}`;
    const key = this.unanswered?.request === request ? this.unanswered.key : crypto.randomUUID();
    this.unanswered = { request, key };
    try {
      const url = `${this.url()}/${this.transferPath()}`;
      await this.api.transferMoney(url, amount, outcome, key);
      this.unanswered = null;
      if (outcome === 'SUCCESS') {
        this.notice.set($localize`${this.action()} ${formatPrice(amount)} เรียบร้อย`);
        this.page.set(0);
      } else {
        this.error.set(
          outcome === 'FAILURE'
            ? $localize`ธนาคารปฏิเสธรายการนี้ ยอดเงินไม่เปลี่ยน`
            : $localize`ธนาคารไม่ตอบกลับ ยอดเงินไม่เปลี่ยน ลองใหม่ได้`,
        );
      }
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status >= 400 && error.status < 500) {
        this.unanswered = null;
      }
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      this.wallet.reload();
      this.entries.reload();
    }
  }
}
