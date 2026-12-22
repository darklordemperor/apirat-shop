import { expect, test } from '@playwright/test';

// Needs api-gateway and catalog-service running: the listing is rendered from real catalog data.
test('renders the catalog listing on the server', async ({ page, request }) => {
  const html = await (await request.get('/')).text();
  expect(html).toContain('data-testid="product-grid"');

  await page.goto('/');
  await expect(page.getByTestId('top-header')).toBeVisible();
  await expect(page.getByTestId('product-grid')).toBeVisible();
});

test('sends pages that search engines understand and other sites cannot misuse', async ({
  request,
}) => {
  const sitemap = await (await request.get('/sitemap.xml')).text();
  expect(await (await request.get('/robots.txt')).text()).toContain('Disallow: /cart');

  const path = new URL(sitemap.match(/<loc>([^<]*\/products\/[^<]*)<\/loc>/)![1]).pathname;
  const product = await request.get(path);
  expect(await product.text()).toContain('property="og:title"');
  expect(product.headers()['x-frame-options']).toBe('DENY');
});

test('keeps the price filter in the address', async ({ page }) => {
  await page.goto('/?minPrice=100&maxPrice=300&mall=true');
  const grid = page.getByTestId('product-grid');
  await expect(grid.getByRole('link').first()).toBeVisible();
  const mall = await grid.getByRole('link').count();
  await page.goto('/?minPrice=100&maxPrice=300');
  await expect(grid.getByRole('link').first()).toBeVisible();
  expect(await grid.getByRole('link').count()).toBeGreaterThanOrEqual(mall);
});

test('answers 404 for an unknown product', async ({ page }) => {
  const response = await page.goto('/products/no-such-product');
  expect(response?.status()).toBe(404);
  await expect(page.getByRole('heading', { name: 'ไม่พบสินค้านี้' })).toBeVisible();
});

test('opens the page of the shop that sells a product', async ({ page }) => {
  await page.goto('/');
  await page.getByTestId('product-grid').getByRole('link').first().click();
  const shop = page.locator('a[href^="/shops/"]').first();
  const name = await shop.innerText();
  await shop.click();
  await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible();
  await expect(page.getByTestId('product-grid')).toBeVisible();
});
