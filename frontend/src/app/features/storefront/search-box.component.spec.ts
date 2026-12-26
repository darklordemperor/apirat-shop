import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { SearchBoxComponent } from './search-box.component';

describe('SearchBoxComponent', () => {
  it('offers earlier and popular searches while it is empty', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SearchBoxComponent);
    const searched = vi.fn();
    fixture.componentInstance.searched.subscribe(searched);
    fixture.detectChanges();
    const element: HTMLElement = fixture.nativeElement;
    const field = element.querySelector('input')!;
    for (const text of ['Lamp', ' Mug ', 'Lamp']) {
      field.value = text;
      fixture.componentInstance.remember();
    }
    const labels = () =>
      [...element.querySelectorAll('[role="option"]')].map(
        (option) => option.querySelector('span:last-child')!.textContent,
      );

    field.value = '';
    field.dispatchEvent(new Event('focus'));
    fixture.detectChanges();
    http.expectOne('/api/v1/products/popular-searches').flush(['mug', 'keyboard']);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(labels()).toEqual(['Lamp', 'Mug', 'ล้างประวัติการค้นหา', 'keyboard']);
    });

    element.querySelectorAll<HTMLElement>('[role="option"]')[3].click();
    expect(searched).toHaveBeenCalledWith('keyboard');
    expect(field.value).toBe('keyboard');
    fixture.detectChanges();
    expect(labels()).toEqual([]);

    field.value = '';
    field.dispatchEvent(new Event('focus'));
    fixture.detectChanges();
    element.querySelectorAll<HTMLElement>('[role="option"]')[2].click();
    field.dispatchEvent(new Event('focus'));
    fixture.detectChanges();
    expect(labels()).toEqual(['mug', 'keyboard']);
    // Nobody is logged in, so nothing is counted
    http.verify();
  });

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
