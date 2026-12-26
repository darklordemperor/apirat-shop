import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { UrlSerializer } from '@angular/router';
import { ManagedBanner } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin-api';
import { problemMessage } from '../../core/api/problem';
import { toDateTimeInput } from '../../shared/format-date-time';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';
import { PICTURE_TYPES } from '../seller/picture-picker.component';
import { coverPicture } from '../seller/square-picture';

@Component({
  selector: 'app-banner-form',
  imports: [ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <form
      class="space-y-3"
      (submit)="$event.preventDefault(); save(title.value, link.value, starts.value, ends.value)"
    >
      @if (shown(); as url) {
        <img
          class="aspect-3/1 w-full max-w-xl rounded-xl bg-surface-canvas object-cover"
          width="1500"
          height="500"
          alt=""
          [src]="url"
        />
      }
      <div class="flex flex-wrap items-center gap-3">
        <label
          class="inline-block cursor-pointer rounded-xl border border-border-subtle bg-surface-card px-4 py-2 font-medium focus-within:outline-2 focus-within:outline-brand-primary hover:bg-surface-canvas"
        >
          <ng-container i18n>เลือกรูปแบนเนอร์</ng-container>
          <input
            #file
            class="sr-only"
            type="file"
            [accept]="types"
            (change)="choose(file.files?.[0]); file.value = ''"
          />
        </label>
        <p i18n class="text-xs text-ink-muted">ภาพกว้าง 3 ต่อ 1 ระบบตัดจากกลางภาพให้</p>
      </div>
      <div class="grid gap-3 sm:grid-cols-2">
        <label class="block text-xs font-medium">
          <ng-container i18n>ข้อความแทนรูป (อ่านออกเสียงให้คนที่มองไม่เห็นรูป) </ng-container>
          <input
            #title
            class="field-input mt-1"
            required
            maxlength="100"
            [value]="banner()?.title ?? ''"
          />
        </label>
        <label class="block text-xs font-medium">
          <ng-container i18n>ลิงก์ในเว็บนี้ </ng-container>
          <input
            #link
            class="field-input mt-1 font-mono"
            required
            maxlength="300"
            autocapitalize="none"
            placeholder="/?category=fashion"
            [value]="banner()?.link ?? ''"
          />
        </label>
        <label class="block text-xs font-medium">
          <ng-container i18n>เริ่มแสดง </ng-container>
          <input
            #starts
            class="field-input mt-1"
            type="datetime-local"
            required
            [value]="startsAt()"
          />
        </label>
        <label class="block text-xs font-medium">
          <ng-container i18n>สิ้นสุด (เว้นว่างได้) </ng-container>
          <input #ends class="field-input mt-1" type="datetime-local" [value]="endsAt()" />
        </label>
      </div>
      @if (error()) {
        <p class="text-danger" role="alert">{{ error() }}</p>
      }
      <div class="flex gap-2">
        <app-shop-button i18n type="submit" [disabled]="busy()">บันทึกแบนเนอร์</app-shop-button>
        <app-shop-button i18n variant="secondary" (pressed)="finished.emit()"
          >ยกเลิก</app-shop-button
        >
      </div>
    </form>
  `,
})
export class BannerFormComponent {
  private readonly api = inject(AdminApi);
  private readonly addresses = inject(UrlSerializer);

  /** Null for a new one. */
  readonly banner = input.required<ManagedBanner | null>();
  readonly finished = output();

  protected readonly types = PICTURE_TYPES;
  private readonly now = new Date().toISOString();
  protected readonly startsAt = computed(() =>
    toDateTimeInput(this.banner()?.startsAt ?? this.now),
  );
  protected readonly endsAt = computed(() => {
    const end = this.banner()?.endsAt;
    return end ? toDateTimeInput(end) : '';
  });
  /** Also set after creating one, so a failed picture upload does not create it again. */
  private readonly savedId = linkedSignal(() => this.banner()?.id);
  /** Chosen but not uploaded yet. */
  private readonly picture = signal<{ readonly file: Blob; readonly url: string } | null>(null);
  protected readonly shown = computed(() => this.picture()?.url ?? this.banner()?.imageUrl);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  constructor() {
    inject(DestroyRef).onDestroy(() => this.release());
  }

  protected async choose(file: File | undefined): Promise<void> {
    if (!file) {
      return;
    }
    this.error.set('');
    try {
      const picture = await coverPicture(file);
      this.release();
      this.picture.set({ file: picture, url: URL.createObjectURL(picture) });
    } catch {
      this.error.set($localize`เปิดรูปนี้ไม่ได้ กรุณาใช้ไฟล์ JPEG, PNG หรือ WebP`);
    }
  }

  async save(title: string, address: string, startsAt: string, endsAt: string): Promise<void> {
    const link = withoutSite(address.trim());
    const picture = this.picture();
    if (!/^\/(?!\/)\S*$/.test(link) || !this.opens(link)) {
      this.error.set($localize`ใช้ได้เฉพาะลิงก์ในเว็บนี้ เช่น /shops/… หรือ /?category=fashion`);
      return;
    }
    if (endsAt && new Date(endsAt) <= new Date(startsAt)) {
      this.error.set($localize`เวลาสิ้นสุดต้องอยู่หลังเวลาเริ่ม`);
      return;
    }
    if (!this.shown()) {
      this.error.set($localize`กรุณาเลือกรูปแบนเนอร์`);
      return;
    }
    this.busy.set(true);
    this.error.set('');
    try {
      const saved = await this.api.saveBanner(
        {
          title: title.trim(),
          link,
          startsAt: new Date(startsAt).toISOString(),
          endsAt: endsAt ? new Date(endsAt).toISOString() : null,
        },
        this.savedId(),
      );
      this.savedId.set(saved.id);
      if (picture) {
        await this.api.setBannerPicture(saved.id, picture.file);
      }
      this.finished.emit();
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }

  private opens(link: string): boolean {
    try {
      this.addresses.parse(link);
      return true;
    } catch {
      return false;
    }
  }

  private release(): void {
    const picture = this.picture();
    if (picture) {
      URL.revokeObjectURL(picture.url);
    }
  }
}

/** The part of a copied address that stays the same in every language, like "/shops/…". */
function withoutSite(address: string): string {
  const site = document.baseURI;
  return address.startsWith(site) ? `/${address.slice(site.length)}` : address;
}
