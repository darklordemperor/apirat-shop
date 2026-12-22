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
