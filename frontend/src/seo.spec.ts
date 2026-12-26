import { robotsTxt, sitemapXml } from './seo';

describe('files for search engines', () => {
  it('closes the pages that need a login and names the sitemap', () => {
    const lines = robotsTxt('https://shop.test').split('\n');
    expect(lines).toContain('Disallow: /cart');
    expect(lines).not.toContain('Disallow: /');
    expect(lines).toContain('Sitemap: https://shop.test/sitemap.xml');
  });

  it('lists every product and shop with its full address', () => {
    const xml = sitemapXml('https://shop.test', {
      products: [{ slug: 'a&b', updatedAt: '2026-12-22T00:00:00Z' }],
      shops: [{ id: 's1', updatedAt: '2026-12-21T00:00:00Z' }],
    });
    const urls = new DOMParser().parseFromString(xml, 'application/xml').querySelectorAll('url');
    expect([...urls].map((url) => url.querySelector('loc')?.textContent)).toEqual([
      'https://shop.test/',
      'https://shop.test/products/a%26b',
      'https://shop.test/shops/s1',
    ]);
    expect(urls[1].querySelector('lastmod')?.textContent).toBe('2026-12-22T00:00:00Z');
  });
});
