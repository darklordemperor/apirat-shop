export interface SitemapContent {
  readonly products: readonly { readonly slug: string; readonly updatedAt: string }[];
  readonly shops: readonly { readonly id: string; readonly updatedAt: string }[];
}

/** Pages that need a login, or a choice, are useless in search results. "/sell" covers "/seller" as well. */
export function robotsTxt(origin: string): string {
  const closed = [
    '/admin',
    '/sell',
    '/compare',
    '/cart',
    '/checkout',
    '/orders',
    '/notifications',
    '/messages',
    '/membership',
    '/addresses',
    '/points',
    '/security',
    '/wallet',
    '/wishlist',
    '/following',
    '/staff-invitations',
    '/unauthorized',
  ];
  return [
    'User-agent: *',
    ...closed.map((path) => `Disallow: ${path}`),
    ...closed.map((path) => `Disallow: /en${path}`),
    '',
    `Sitemap: ${origin}/sitemap.xml`,
    '',
  ].join('\n');
}

export function sitemapXml(origin: string, content: SitemapContent): string {
  const entry = (path: string, updatedAt?: string) =>
    `<url><loc>${origin}${path}</loc>${updatedAt ? `<lastmod>${updatedAt}</lastmod>` : ''}</url>`;
  return [
    '<?xml version="1.0" encoding="UTF-8"?>',
    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
    entry('/'),
    ...content.products.map(({ slug, updatedAt }) =>
      entry(`/products/${encodeURIComponent(slug)}`, updatedAt),
    ),
    ...content.shops.map(({ id, updatedAt }) =>
      entry(`/shops/${encodeURIComponent(id)}`, updatedAt),
    ),
    '</urlset>',
    '',
  ].join('\n');
}
