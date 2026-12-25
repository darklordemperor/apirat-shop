import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ProductImport } from '../../core/api/api.models';
import { codeMessage, problemMessage } from '../../core/api/problem';
import { SellerApi } from '../../core/api/seller-api';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

/** Many products at once: the file of all products, edited in a spreadsheet and sent back. */
@Component({
  selector: 'app-product-csv-page',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="mx-auto max-w-2xl space-y-4 text-sm">
      <a routerLink="/seller" class="font-semibold text-brand-primary hover:underline">
        ← Seller Center
      </a>
      <h1 i18n class="text-xl font-bold text-ink-primary">เพิ่มและแก้ไขสินค้าด้วยไฟล์</h1>

      <section class="panel space-y-3" aria-labelledby="step-download">
        <h2 i18n id="step-download" class="font-bold">1. ดาวน์โหลดสินค้าของร้าน</h2>
        <p i18n class="text-ink-muted">
          เปิดได้ใน Excel หรือ Google Sheets ถ้ายังไม่มีสินค้าจะได้ไฟล์เปล่าที่มีหัวคอลัมน์ให้กรอก
        </p>
        <a
          i18n
          href="/api/v1/seller/products/csv"
          download="products.csv"
          class="inline-block rounded-xl border border-border-subtle px-4 py-2 font-semibold hover:bg-surface-canvas"
        >
          ดาวน์โหลด products.csv
        </a>
      </section>

      <section class="panel space-y-3" aria-labelledby="step-edit">
        <h2 i18n id="step-edit" class="font-bold">2. แก้ไขไฟล์</h2>
        <ul class="list-disc space-y-1 pl-5 text-ink-muted">
          <li i18n>หนึ่งแถวคือหนึ่งแบบของสินค้า เช่น เสื้อไซซ์ M และ L คือ 2 แถว</li>
          <li i18n>สินค้าใหม่ให้เว้น product_id ว่าง แถวที่ชื่อเหมือนกันจะเป็นสินค้าเดียวกัน</li>
          <li i18n>
            category ใช้ชื่อหมวดหมู่ตามที่เห็นในร้าน ถ้าชื่อหมวดย่อยซ้ำกันให้เขียนหมวดหลักนำหน้า เช่น เสื้อผ้า &gt; เสื้อยืด
          </li>
          <li i18n>ถ้าลบแถวของแบบหนึ่งออก แบบนั้นจะเลิกขาย แต่ถ้าลบทุกแถวของสินค้า สินค้านั้นจะไม่ถูกแตะต้อง</li>
          <li i18n>
            sale_quantity และ sale_per_customer คือจำนวนชิ้นที่ขายในราคาลด และจำนวนที่แต่ละคนซื้อได้
            เว้นว่างถ้าไม่จำกัด
          </li>
          <li i18n>preorder_ships_on คือวันที่เริ่มส่งสินค้าที่เปิดให้สั่งจอง เช่น 2027-01-31 เว้นว่างถ้ามีของแล้ว</li>
          <li i18n>weight_grams คือน้ำหนักต่อชิ้นรวมกล่อง หน่วยเป็นกรัม ใช้คิดค่าจัดส่ง</li>
          <li i18n>opening_stock คือสต็อกเริ่มต้นของแบบที่เพิ่มใหม่เท่านั้น แบบที่มีอยู่แล้วแก้ที่หน้าสต็อก</li>
          <li i18n>รูปสินค้าเพิ่มที่หน้าแก้ไขสินค้า</li>
        </ul>
      </section>

      <section class="panel space-y-3" aria-labelledby="step-upload">
        <h2 i18n id="step-upload" class="font-bold">3. อัปโหลดกลับ</h2>
        <form
          class="flex flex-wrap items-end gap-3"
          (submit)="$event.preventDefault(); upload(file.files?.[0])"
        >
          <label class="min-w-0 flex-1 font-medium">
            <ng-container i18n>ไฟล์ CSV </ng-container>
            <input
              #file
              type="file"
              accept=".csv,text/csv"
              required
              class="field-input mt-1"
              (change)="result.set(null); error.set('')"
            />
          </label>
          <app-shop-button type="submit" [disabled]="busy()">
            @if (busy()) {
              <ng-container i18n>กำลังบันทึก…</ng-container>
            } @else {
              <ng-container i18n>อัปโหลด</ng-container>
            }
          </app-shop-button>
        </form>
        @if (error()) {
          <p class="text-danger" role="alert">{{ error() }}</p>
        }
        @if (result(); as done) {
          <p i18n role="status" class="font-medium" data-testid="import-result">
            เพิ่มใหม่ {{ done.created }} · แก้ไข {{ done.updated }} · เหมือนเดิม {{ done.unchanged }} ·
            ไม่ได้บันทึก {{ done.errors.length }} รายการ
          </p>
          @if (done.errors.length > 0) {
            <ul class="divide-y divide-border-subtle" aria-label="สินค้าที่ไม่ได้บันทึก" i18n-aria-label>
              @for (problem of done.errors; track problem.line) {
                <li class="py-2">
                  <p i18n class="font-medium break-words">
                    บรรทัด {{ problem.line }}: {{ problem.product || noName }}
                  </p>
                  <p class="text-danger">{{ codeMessage(problem.code, problem.field) }}</p>
                </li>
              }
            </ul>
            <p i18n class="text-ink-muted">
              แก้เฉพาะรายการเหล่านี้แล้วอัปโหลดไฟล์เดิมอีกครั้งได้ รายการที่บันทึกแล้วจะไม่ซ้ำ
            </p>
          }
        }
      </section>
    </section>
  `,
})
export class ProductCsvPageComponent {
  private readonly api = inject(SellerApi);

  readonly noName = $localize`(ไม่มีชื่อ)`;
  readonly busy = signal(false);
  readonly error = signal('');
  readonly result = signal<ProductImport | null>(null);
  readonly codeMessage = codeMessage;

  async upload(file: File | undefined): Promise<void> {
    if (!file || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.result.set(null);
    try {
      this.result.set(await this.api.importProducts(file));
    } catch (error) {
      this.error.set(problemMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
