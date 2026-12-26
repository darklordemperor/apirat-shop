import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AdminSearchPageComponent } from './admin-search.page';

const SYNONYMS = '/api/v1/admin/search/synonyms';
const MISSED = '/api/v1/admin/search/missed';

describe('AdminSearchPageComponent', () => {
  it('turns a search without a result into words that mean the same', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminSearchPageComponent);
    const element: HTMLElement = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne(SYNONYMS).flush([]);
    http.expectOne(MISSED).flush([{ term: 'มือถือ', customers: 3 }]);
    await fixture.whenStable();

    element.querySelector<HTMLButtonElement>('[data-testid="missed"] button')!.click();
    await fixture.whenStable();
    const words = element.querySelector('input')!;
    expect(words.value).toBe('มือถือ, ');
    const page = fixture.componentInstance;
    await page.save(words.value);
    expect(page.error()).toContain('2–10');

    const saving = page.save('มือถือ, โทรศัพท์ ,');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'POST', url: SYNONYMS });
    expect(request.request.body).toEqual({ words: ['มือถือ', 'โทรศัพท์'] });
    request.flush({});
    await saving;
    fixture.detectChanges();
    http.expectOne(SYNONYMS).flush([{ id: 'g1', words: ['มือถือ', 'โทรศัพท์'] }]);
    http.expectOne(MISSED).flush([]);
    await fixture.whenStable();
    expect(words.value).toBe('');
    expect(element.querySelector('[data-testid="synonyms"]')?.textContent).toContain(
      'มือถือ, โทรศัพท์',
    );
    expect(element.textContent).toContain('ลูกค้าเจอทุกอย่างที่ค้น');
  });
});
