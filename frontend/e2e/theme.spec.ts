import { expect } from '@playwright/test';
import { test } from './test';

test('people switch to dark, and the server remembers it', async ({ page }) => {
  await page.emulateMedia({ colorScheme: 'light' });
  await page.goto('/');
  await page.waitForLoadState('networkidle');
  const background = () =>
    page.evaluate(() => getComputedStyle(document.body).getPropertyValue('background-color'));
  const light = await background();

  await page.getByRole('button', { name: 'สลับโหมดสว่าง/มืด' }).first().click();
  const dark = await background();
  expect(dark).not.toBe(light);

  // In the page itself, so nothing flashes before the scripts run
  const html = await (await page.request.get('/products/ceramic-mug')).text();
  expect(html).toContain('<html data-theme="dark"');
  await page.reload();
  expect(await background()).toBe(dark);

  await page.getByRole('button', { name: 'สลับโหมดสว่าง/มืด' }).first().click();
  expect(await background()).toBe(light);
  await page.emulateMedia({ colorScheme: 'dark' });
  expect(await background()).toBe(dark);
});
