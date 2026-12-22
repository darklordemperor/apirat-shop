import { expect, test } from '@playwright/test';

// Needs api-gateway and catalog-service running: the listing is rendered from real catalog data.
test('renders the catalog listing on the server', async ({ page, request }) => {
  const html = await (await request.get('/')).text();
  expect(html).toContain('data-testid="product-grid"');

  await page.goto('/');
  await expect(page.getByTestId('top-header')).toBeVisible();
  await expect(page.getByTestId('product-grid')).toBeVisible();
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
