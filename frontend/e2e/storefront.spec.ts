import { expect } from '@playwright/test';
import { test } from './test';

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

// ZAP does not look at this part of the address, see docker/zap/rules.tsv
test('repeats a category from the address only encoded', async ({ request }) => {
  const html = await (
    await request.get('/', { params: { category: '"><script>alert(1)</script>' } })
  ).text();
  expect(html).toContain('category=%22%3E%3Cscript%3Ealert(1)%3C%2Fscript%3E');
  expect(html).not.toContain('<script>alert(1)');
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

test('remembers in the browser which products somebody looked at', async ({ page }) => {
  await page.goto('/products/ceramic-mug');
  const name = await page.getByRole('heading', { level: 1 }).innerText();
  // Remembered once the scripts run
  await page.waitForFunction(() => localStorage.getItem('recently-viewed'));
  await page.goto('/');
  const viewed = page.getByTestId('recently-viewed');
  await expect(viewed).toContainText(name);
  await viewed.getByRole('button', { name: 'ล้างรายการ' }).click();
  await expect(viewed).toBeHidden();
  await page.reload();
  await expect(page.getByTestId('product-grid')).toBeVisible();
  await expect(viewed).toBeHidden();
});

test('changes the language and remembers it', async ({ page }) => {
  await page.goto('/?mall=true');
  await page.getByRole('link', { name: 'EN', exact: true }).first().click();
  await expect(page).toHaveURL('/en/?mall=true');
  await expect(page.locator('html')).toHaveAttribute('lang', 'en');
  await expect(page.getByRole('heading', { name: 'Many shops in one place' })).toBeVisible();

  // A link without a language, like the one that a login returns to
  await page.goto('/products/ceramic-mug');
  await expect(page).toHaveURL('/en/products/ceramic-mug');
  await page.goto('/');
  await page.getByRole('link', { name: 'ไทย', exact: true }).first().click();
  await expect(page).toHaveURL('/');
  await expect(page.locator('html')).toHaveAttribute('lang', 'th');
});

test('suggests products while typing and finds misspelled ones', async ({ page }) => {
  await page.goto('/');
  const search = page.getByRole('combobox', { name: 'ค้นหาสินค้าหรือร้านค้า' });
  // The page must be alive before the field reacts
  await expect(async () => {
    await search.fill('');
    await search.fill('แก้วเซ');
    await expect(page.getByRole('option').first()).toContainText('แก้วเซรามิก', { timeout: 2_000 });
  }).toPass();
  await search.press('ArrowDown');
  await search.press('Enter');
  await expect(page).toHaveURL(/\/products\/ceramic-mug/);

  await page.goto(`/?q=${encodeURIComponent('แก้วเซลามิก')}`);
  await expect(page.getByText('แสดงสินค้าที่ชื่อใกล้เคียงแทน')).toBeVisible();
  await expect(page.getByTestId('product-grid')).toContainText('แก้วเซรามิก');
});
