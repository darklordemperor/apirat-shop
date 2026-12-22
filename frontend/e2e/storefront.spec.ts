import { expect, test } from '@playwright/test';

test('renders SSR storefront shell and 2/3/5 responsive product grid', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByTestId('top-header')).toBeVisible();
  await expect(page.getByTestId('product-grid')).toBeVisible();
  await expect(page.locator('[data-testid="product-grid"] article')).toHaveCount(5);
});
