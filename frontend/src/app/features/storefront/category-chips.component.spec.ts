import { TestBed } from '@angular/core/testing';
import { CategoryChipsComponent } from './category-chips.component';

describe('CategoryChipsComponent', () => {
  it('shows what is below the chosen category, and goes back up', () => {
    const fixture = TestBed.createComponent(CategoryChipsComponent);
    const picked: (string | null)[] = [];
    fixture.componentInstance.picked.subscribe((slug) => picked.push(slug));
    fixture.componentRef.setInput('categories', [
      { id: '1', slug: 'fashion', name: 'Fashion', parentId: null },
      { id: '2', slug: 'shirts', name: 'Shirts', parentId: '1' },
      { id: '3', slug: 'pants', name: 'Pants', parentId: '1' },
      { id: '4', slug: 'toys', name: 'Toys', parentId: null },
    ]);
    const element = fixture.nativeElement as HTMLElement;
    const buttons = () => [...element.querySelectorAll('button')];
    const show = (slug: string | null) => {
      fixture.componentRef.setInput('selected', slug);
      fixture.detectChanges();
      return {
        all: buttons().map((button) => button.textContent.trim()),
        pressed: buttons()
          .filter((button) => button.ariaPressed === 'true')
          .map((button) => button.textContent.trim()),
      };
    };

    expect(show(null)).toEqual({ all: ['ทั้งหมด', 'Fashion', 'Toys'], pressed: ['ทั้งหมด'] });
    expect(show('toys').all).toEqual(['ทั้งหมด', 'Fashion', 'Toys']);
    expect(show('fashion').pressed).toEqual(['Fashion']);
    expect(show('shirts')).toEqual({
      all: ['ทั้งหมด', 'Fashion', 'Toys', 'Shirts', 'Pants'],
      pressed: ['Fashion', 'Shirts'],
    });

    buttons()[4].click();
    // The chosen one again leads to all of its main category
    buttons()[3].click();
    buttons()[0].click();
    expect(picked).toEqual(['pants', 'fashion', null]);
  });
});
