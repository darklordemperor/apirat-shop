import { TestBed } from '@angular/core/testing';
import { ProductImageComponent } from './product-image.component';

describe('ProductImageComponent', () => {
  it('shows the picture, or the first letter without one', async () => {
    const fixture = TestBed.createComponent(ProductImageComponent);
    const element: HTMLElement = fixture.nativeElement;
    fixture.componentRef.setInput('name', 'แก้ว');
    fixture.componentRef.setInput('url', '/product-images/mug.webp?v=1');
    await fixture.whenStable();
    expect(element.querySelector('img')?.getAttribute('src')).toBe('/product-images/mug.webp?v=1');
    expect(element.querySelector('img')?.alt).toBe('แก้ว');

    fixture.componentRef.setInput('url', null);
    await fixture.whenStable();
    expect(element.querySelector('img')).toBeNull();
    expect(element.textContent?.trim()).toBe('ก');
  });
});
