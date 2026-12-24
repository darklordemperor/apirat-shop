import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RecentlyViewed } from '../../core/recently-viewed';
import { RecentlyViewedComponent } from './recently-viewed.component';

const MUG = {
  id: 'b',
  slug: 'mug',
  name: 'Mug',
  imageUrl: null,
  minPrice: 10,
  regularMinPrice: 10,
};

describe('RecentlyViewedComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<RecentlyViewedComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  async function show(except?: string): Promise<HTMLElement> {
    fixture = TestBed.createComponent(RecentlyViewedComponent);
    fixture.componentRef.setInput('except', except);
    fixture.detectChanges();
    return fixture.nativeElement;
  }

  it('shows the others, latest first, until somebody clears them', async () => {
    const viewed = TestBed.inject(RecentlyViewed);
    ['a', 'b', 'c', 'a'].forEach((id) => viewed.add(id));
    const page = await show('c');
    http.expectOne('/api/v1/products/cards?ids=a,b').flush([MUG]);
    await fixture.whenStable();
    expect(page.textContent).toContain('Mug');

    page.querySelector('button')!.click();
    await fixture.whenStable();
    expect(page.querySelector('section')).toBeNull();
    expect(localStorage.length).toBe(0);
  });

  it('does not load again when the product of the page is added', async () => {
    const viewed = TestBed.inject(RecentlyViewed);
    for (let i = 0; i < 20; i++) {
      viewed.add(`p${i}`);
    }
    await show('new');
    http.expectOne((request) => request.params.get('ids')!.split(',').length === 12).flush([MUG]);
    viewed.add('new');
    await fixture.whenStable();
    expect(http.match(() => true)).toHaveLength(0);
  });

  it('starts empty with something unreadable', async () => {
    localStorage.setItem('recently-viewed', '{oops');
    expect(TestBed.inject(RecentlyViewed).items()).toEqual([]);
    await show();
    http.verify();
  });
});
