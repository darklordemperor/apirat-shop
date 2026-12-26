import { REQUEST_CONTEXT } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { PageMeta } from './page-meta';

const content = (selector: string) =>
  document.head.querySelector(selector)?.getAttribute('content');

describe('PageMeta', () => {
  it('describes a page with full addresses and forgets the picture of the page before', () => {
    TestBed.configureTestingModule({
      providers: [{ provide: REQUEST_CONTEXT, useValue: { publicOrigin: 'https://shop.test' } }],
    });
    const meta = TestBed.inject(PageMeta);

    meta.describe({
      title: 'Tee',
      description: `Soft\n  cotton ${'x'.repeat(300)}`,
      path: '/products/tee',
      imageUrl: '/pictures/1',
      type: 'product',
    });
    expect(content('meta[property="og:image"]')).toBe('https://shop.test/pictures/1');
    expect(content('meta[property="og:type"]')).toBe('product');
    expect(content('meta[name="description"]')).toMatch(/^Soft cotton x+…$/);
    expect(content('meta[name="description"]')).toHaveLength(160);

    meta.describe({ title: 'Shop', description: 'Mugs', path: '/shops/1' });
    expect(content('meta[property="og:image"]')).toBeUndefined();
    expect(document.head.querySelectorAll('link[rel="canonical"]')).toHaveLength(1);
    expect(document.head.querySelector('link[rel="canonical"]')?.getAttribute('href')).toBe(
      'https://shop.test/shops/1',
    );
    const languages = [...document.head.querySelectorAll('link[rel="alternate"]')];
    expect(languages.map((link) => link.getAttribute('href'))).toEqual([
      'https://shop.test/shops/1',
      'https://shop.test/en/shops/1',
      'https://shop.test/shops/1',
    ]);
  });
});
