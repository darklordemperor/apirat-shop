import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { SearchBoxComponent } from './search-box.component';

describe('SearchBoxComponent', () => {
  it('suggests while typing, and the keyboard can choose', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(SearchBoxComponent);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    const field = element.querySelector('input')!;
    const press = (key: string) => {
      const event = new KeyboardEvent('keydown', { key, cancelable: true });
      field.dispatchEvent(event);
      fixture.detectChanges();
      return event;
    };

    for (const text of ['m', 'mu', 'mug']) {
      field.value = text;
      field.dispatchEvent(new Event('input'));
    }
    const request = await vi.waitFor(() =>
      http.expectOne((sent) => sent.url === '/api/v1/products/suggestions'),
    );
    expect(request.request.params.get('q')).toBe('mug');
    // Nothing is chosen yet, so the form is sent as it is
    expect(press('Enter').defaultPrevented).toBe(false);
    field.dispatchEvent(new Event('input'));
    request.flush({
      products: [{ id: 'p', slug: 'mug-1', name: 'Mug', imageUrl: null }],
      categories: [],
      shops: [{ id: 's', name: 'Mug shop' }],
    });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(element.querySelectorAll('[role="option"]')).toHaveLength(2);
    });

    press('ArrowDown');
    press('ArrowDown');
    expect(field.getAttribute('aria-activedescendant')).toBe('suggestion-1');
    expect(press('Enter').defaultPrevented).toBe(true);
    expect(navigate).toHaveBeenCalledWith(['/products', 'mug-1']);
    expect(element.querySelectorAll('[role="option"]')).toHaveLength(0);
  });
});
