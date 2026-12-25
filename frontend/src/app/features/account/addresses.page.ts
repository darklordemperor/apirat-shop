import { httpResource } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ReactiveFormsModule } from '@angular/forms';
import { MAX_ADDRESSES, SavedAddress } from '../../core/api/api.models';
import { problemMessage } from '../../core/api/problem';
import { ShopApi } from '../../core/api/shop-api';
import { formatPhone } from '../../shared/phone-number';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { SkeletonComponent } from '../../shared/ui/skeleton.component';
import { AddressFieldsComponent, addressForm } from './address-fields.component';

@Component({
  selector: 'app-addresses-page',
  imports: [AddressFieldsComponent, ReactiveFormsModule, ShopButtonComponent, SkeletonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <h1 i18n class="text-xl font-bold text-ink-primary">ที่อยู่จัดส่ง</h1>
        @if (editing() === undefined && addresses.hasValue()) {
          <app-shop-button i18n [disabled]="addresses.value().length >= max" (pressed)="edit(null)">
            + เพิ่มที่อยู่
          </app-shop-button>
        }
      </div>

      @if (error()) {
        <p class="panel text-sm text-danger" role="alert">{{ error() }}</p>
      }

      @if (editing() !== undefined) {
        <form
          class="panel max-w-xl space-y-3 text-sm"
          [formGroup]="form"
          (ngSubmit)="save()"
          data-testid="address-form"
        >
          <h2 class="font-bold">
            @if (editing()) {
              <ng-container i18n>แก้ไขที่อยู่</ng-container>
            } @else {
              <ng-container i18n>เพิ่มที่อยู่</ng-container>
            }
          </h2>
          <app-address-fields [form]="form" />
          <div class="flex gap-3">
            <app-shop-button i18n type="submit" [disabled]="busy()">บันทึก</app-shop-button>
            <app-shop-button i18n variant="secondary" (pressed)="editing.set(undefined)">
              ยกเลิก
            </app-shop-button>
          </div>
        </form>
      }

      @if (addresses.error()) {
        <div class="panel text-sm" role="alert">
          <p class="mb-3 text-danger">{{ message(addresses.error()) }}</p>
          <app-shop-button i18n variant="secondary" (pressed)="addresses.reload()">
            ลองใหม่
          </app-shop-button>
        </div>
      } @else if (!addresses.hasValue()) {
        <div class="grid gap-3 md:grid-cols-2">
          <app-skeleton shape="rows" [count]="1" />
          <app-skeleton shape="rows" [count]="1" />
        </div>
      } @else {
        <ul class="grid gap-3 md:grid-cols-2">
          @for (item of addresses.value(); track item.id) {
            <li class="panel flex flex-col text-sm" data-testid="saved-address">
              <p class="font-semibold">
                {{ item.recipientName }}
                @if (item.isDefault) {
                  <span
                    i18n
                    class="ml-1 rounded-full bg-brand-accent px-2 py-0.5 text-xs font-medium text-brand-primary"
                  >
                    ค่าเริ่มต้น
                  </span>
                }
              </p>
              <p class="text-ink-muted">{{ phone(item.phone) }}</p>
              <p class="mt-1 break-words whitespace-pre-line">
                {{ item.address }} {{ item.postalCode }}
              </p>
              <div class="mt-auto flex flex-wrap items-center gap-4 pt-3 font-medium">
                <button
                  i18n
                  type="button"
                  class="text-brand-primary hover:underline"
                  (click)="edit(item)"
                >
                  แก้ไข
                </button>
                @if (!item.isDefault) {
                  <button
                    i18n
                    type="button"
                    class="text-brand-primary hover:underline"
                    [disabled]="busy()"
                    (click)="makeDefault(item)"
                  >
                    ตั้งเป็นค่าเริ่มต้น
                  </button>
                }
                <button
                  i18n
                  type="button"
                  class="border-l border-border-subtle pl-4 text-danger hover:underline"
                  [disabled]="busy()"
                  (click)="remove(item)"
                >
                  ลบ
                </button>
              </div>
            </li>
          } @empty {
            <li i18n class="panel text-sm text-ink-muted md:col-span-2">
              ยังไม่มีที่อยู่ที่บันทึกไว้ เพิ่มไว้แล้วจะเลือกได้ในตะกร้าโดยไม่ต้องกรอกใหม่
            </li>
          }
        </ul>
      }
    </section>
  `,
})
export class AddressesPageComponent {
  private readonly api = inject(ShopApi);

  readonly addresses = httpResource<readonly SavedAddress[]>(() => '/api/v1/users/me/addresses');
  readonly form = addressForm();
  /** Null for a new address, undefined while the form is closed. */
  readonly editing = signal<SavedAddress | null | undefined>(undefined);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly max = MAX_ADDRESSES;
  readonly message = problemMessage;
  readonly phone = formatPhone;

  edit(item: SavedAddress | null): void {
    this.form.reset(item ? { ...item, postalCode: item.postalCode ?? '' } : undefined);
    this.error.set('');
    this.editing.set(item);
  }

  async save(): Promise<void> {
    this.form.markAllAsTouched();
    if (this.form.invalid) {
      return;
    }
    const saved = await this.run(() =>
      this.api.saveAddress(this.form.getRawValue(), this.editing()?.id),
    );
    if (saved) {
      this.editing.set(undefined);
    }
  }

  async makeDefault(item: SavedAddress): Promise<void> {
    await this.run(() => this.api.setDefaultAddress(item.id));
  }

  async remove(item: SavedAddress): Promise<void> {
    if (confirm($localize`ลบที่อยู่ของ ${item.recipientName}?`)) {
      await this.run(() => this.api.deleteAddress(item.id));
      this.editing.set(undefined);
    }
  }

  private async run(action: () => Promise<unknown>): Promise<boolean> {
    this.busy.set(true);
    this.error.set('');
    try {
      await action();
      this.addresses.reload();
      return true;
    } catch (error) {
      this.error.set(problemMessage(error));
      return false;
    } finally {
      this.busy.set(false);
    }
  }
}
