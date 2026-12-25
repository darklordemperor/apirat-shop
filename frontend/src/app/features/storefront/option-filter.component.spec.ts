import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { OptionFilterComponent } from './option-filter.component';

describe('OptionFilterComponent', () => {
  it('offers what the products have, and keeps what is chosen', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(OptionFilterComponent);
    let emitted: readonly string[] = [];
    fixture.componentInstance.chosenChange.subscribe((chosen) => (emitted = chosen));
    fixture.componentRef.setInput('search', { category: 'fashion' });
    fixture.componentRef.setInput('chosen', []);
    fixture.detectChanges();
    http
      .expectOne('/api/v1/products/options?category=fashion')
      .flush([{ name: 'ไซซ์', values: ['S', 'M'] }]);
    await fixture.whenStable();

    const element = fixture.nativeElement as HTMLElement;
    const values = () => [...element.querySelectorAll('button')].map((b) => b.textContent.trim());
    expect(element.querySelector('details')!.open).toBe(false);
    element.querySelectorAll('button')[1].click();
    expect(emitted).toEqual(['ไซซ์:M']);

    fixture.componentRef.setInput('chosen', ['ไซซ์:M', 'สี:ดำ']);
    fixture.componentRef.setInput('search', { category: 'fashion', ready: 'true' });
    fixture.detectChanges();
    // Nothing disappears while the new choices load
    expect(values()).toEqual(['S', 'M', 'ดำ']);
    http.expectOne('/api/v1/products/options?category=fashion&ready=true').flush([]);
    await fixture.whenStable();
    expect(values()).toEqual(['M', 'ดำ']);
    expect(element.querySelector('details')!.open).toBe(true);
    element.querySelector('button')!.click();
    expect(emitted).toEqual(['สี:ดำ']);
  });
});
