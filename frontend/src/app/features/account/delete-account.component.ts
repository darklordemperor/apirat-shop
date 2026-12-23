import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { AuthStore } from '../../core/auth/auth.store';
import { formatPrice } from '../../shared/format-price';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

@Component({
  selector: 'app-delete-account',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <section class="panel space-y-3 text-sm" aria-labelledby="delete-account">
      <h2 i18n id="delete-account" class="font-bold">ลบบัญชี</h2>
      @if (deleted()) {
        <p i18n role="status">ลบบัญชีและออกจากระบบแล้ว ขอบคุณที่ใช้บริการ</p>
        <a i18n routerLink="/" class="font-semibold text-brand-primary hover:underline"
          >ไปหน้าแรก →</a
        >
      } @else if (hasDuties()) {
        <p i18n class="text-ink-muted">
          บัญชีผู้ขายและผู้ดูแลระบบลบเองไม่ได้ เพราะมีร้านค้าหรืองานที่คนอื่นใช้อยู่ กรุณาติดต่อผู้ดูแลระบบ
        </p>
      } @else {
        <p i18n class="text-ink-muted">
          ลบโปรไฟล์ ที่อยู่ รายการโปรด แชต การแจ้งเตือน และสิทธิ์สมาชิกอย่างถาวร กู้คืนไม่ได้
          คำสั่งซื้อที่เสร็จแล้วยังอยู่ในระบบของร้านแต่ไม่มีชื่อและที่อยู่ของคุณ ส่วนรีวิวจะยังแสดงโดยไม่มีชื่อ
          ถ้าไม่ต้องการให้ลบรีวิวก่อน
        </p>
        @if (asking()) {
          <form class="space-y-3" (submit)="$event.preventDefault(); delete(name.value)">
            @if (balance() > 0) {
              <label class="flex items-start gap-2">
                <input
                  type="checkbox"
                  class="mt-1"
                  required
                  [checked]="givesUpBalance()"
                  (change)="givesUpBalance.set($any($event.target).checked)"
                />
                <ng-container i18n>ยอมสละเงินในกระเป๋า {{ price(balance()) }}</ng-container>
              </label>
            }
            <label class="block font-medium">
              <ng-container i18n>พิมพ์ชื่อผู้ใช้ "{{ username() }}" เพื่อยืนยัน </ng-container>
              <input #name class="field-input mt-1" required autocomplete="off" />
            </label>
            @if (error()) {
              <p class="text-danger" role="alert">{{ error() }}</p>
            }
            <div class="flex flex-wrap gap-2">
              <app-shop-button i18n type="submit" [disabled]="busy()">ลบบัญชีถาวร</app-shop-button>
              <app-shop-button i18n variant="secondary" (pressed)="asking.set(false)">
                ไม่ลบ
              </app-shop-button>
            </div>
          </form>
        } @else {
          <button
            i18n
            type="button"
            class="font-medium text-danger hover:underline"
            (click)="asking.set(true)"
          >
            ลบบัญชีของฉัน
          </button>
        }
      }
    </section>
  `,
})
export class DeleteAccountComponent {
  private readonly api = inject(ShopApi);
  private readonly auth = inject(AuthStore);

  readonly hasDuties = computed(() => this.auth.isSeller() || this.auth.isAdmin());
  readonly username = computed(() => this.auth.currentUser()?.username ?? '');
  readonly asking = signal(false);
  readonly givesUpBalance = signal(false);
  readonly deleted = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly price = formatPrice;
  private readonly wallet = httpResource<{ readonly balance: number }>(() =>
    this.asking() ? '/api/v1/wallet' : undefined,
  );
  /** Zero while it is not known; the server asks then. */
  readonly balance = computed(() => (this.wallet.hasValue() ? this.wallet.value().balance : 0));

  async delete(username: string): Promise<void> {
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.deleteAccount(username, this.givesUpBalance());
      this.deleted.set(true);
      await this.auth.logout();
    } catch (error) {
      this.error.set(problemMessage(error));
      this.wallet.reload();
    } finally {
      this.busy.set(false);
    }
  }
}
