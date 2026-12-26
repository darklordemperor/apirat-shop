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

  it('asks for the small copy of uploaded pictures in lists only', async () => {
    const fixture = TestBed.createComponent(ProductImageComponent);
    const source = async (url: string, lazy: boolean) => {
      fixture.componentRef.setInput('url', url);
      fixture.componentRef.setInput('lazy', lazy);
      await fixture.whenStable();
      return fixture.nativeElement.querySelector('img').getAttribute('src');
    };
    fixture.componentRef.setInput('name', 'Mug');
    const uploaded = '/api/v1/products/pictures/1';
    expect(await source(uploaded, false)).toBe(uploaded);
    expect(await source(uploaded, true)).toBe(`${uploaded}?size=small`);
    expect(await source('/product-images/mug.webp', true)).toBe('/product-images/mug.webp');
  });
});
