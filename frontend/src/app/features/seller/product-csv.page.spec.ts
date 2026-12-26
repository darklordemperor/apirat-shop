import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ProductCsvPageComponent } from './product-csv.page';

describe('ProductCsvPageComponent', () => {
  it('sends the file and lists what was not saved', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(ProductCsvPageComponent);
    const file = new File(['name'], 'products.csv');

    const uploading = fixture.componentInstance.upload(file);
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/seller/products/csv');
    expect(request.request.body).toBe(file);
    // Windows calls the type of a CSV file application/vnd.ms-excel
    expect(request.request.headers.get('Content-Type')).toBe('text/csv');
    request.flush({
      created: 2,
      updated: 1,
      unchanged: 0,
      errors: [
        { line: 4, product: 'Mug', code: 'csv-category-unknown', field: null },
        { line: 9, product: '', code: 'field-invalid', field: 'variants[0].sku' },
      ],
    });
    await uploading;
    await fixture.whenStable();

    const text = (fixture.nativeElement as HTMLElement).textContent.replace(/\s+/g, ' ');
    expect(text).toContain('เพิ่มใหม่ 2 · แก้ไข 1 · เหมือนเดิม 0 · ไม่ได้บันทึก 2 รายการ');
    expect(text).toContain('บรรทัด 4: Mug ไม่มีหมวดหมู่ชื่อนี้');
    expect(text).toContain('บรรทัด 9: (ไม่มีชื่อ) กรุณาตรวจสอบ: SKU');
  });
});
