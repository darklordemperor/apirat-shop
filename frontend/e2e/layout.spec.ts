import { expect, Page } from '@playwright/test';
import { signIn } from './sign-in';
import { test } from './test';

// Buttons that move while people press them get lost clicks, or the wrong ones. Only Chromium can measure it.
test.skip(
  ({ browserName }) => browserName !== 'chromium',
  'Other browsers do not report layout shifts',
);

// With a service worker, Playwright does not see all requests
test.use({ serviceWorkers: 'block' });

/** Everything that the page asks for arrives late and one after the other, as on a slow phone. */
async function answerSlowly(page: Page): Promise<void> {
  let next = 0;
  await page.route(/\/api\/v1\/(?!auth|live|browser-reports)/, async (route) => {
    next += 60;
    await new Promise((resolve) => setTimeout(resolve, 200 + (next % 600)));
    await route.continue().catch(() => undefined);
  });
}

/** How much the visible page moved by itself: 0 is not at all, and 0.1 is what Google still calls good. */
async function movement(page: Page): Promise<{ total: number; moved: string[] }> {
  await expect(page.getByText('กำลังโหลด')).toHaveCount(0);
  await page.waitForLoadState('networkidle');
  return page.evaluate(
    () =>
      new Promise<{ total: number; moved: string[] }>((resolve) => {
        new PerformanceObserver((list) => {
          const shifts = list.getEntries() as unknown as {
            value: number;
            sources: { node: Node | null; previousRect: DOMRect; currentRect: DOMRect }[];
          }[];
          resolve({
            total: shifts.reduce((sum, shift) => sum + shift.value, 0),
            moved: shifts.flatMap((shift) =>
              shift.sources.map(
                ({ node, previousRect: from, currentRect: to }) =>
                  `${shift.value.toFixed(3)} "${node?.textContent?.trim().slice(0, 30)}" ${from.x},${from.y} -> ${to.x},${to.y}`,
              ),
            ),
          });
        }).observe({ type: 'layout-shift', buffered: true });
        // Without any shift the observer stays silent
        setTimeout(() => resolve({ total: 0, moved: [] }), 500);
      }),
  );
}

for (const [account, paths] of Object.entries({
  visitor: ['/', '/products/ceramic-mug', '/?mall=true'],
  customer1: [
    '/',
    '/products/ceramic-mug',
    '/cart',
    '/checkout',
    '/orders',
    '/wishlist',
    '/notifications',
  ],
  seller1: [
    '/seller',
    '/seller/orders',
    '/seller/orders/ship',
    '/seller/tax-invoices',
    '/seller/messages',
  ],
})) {
  test(`pages of ${account} stay where they are while they load`, async ({ browser }) => {
    test.slow();
    const page =
      account === 'visitor'
        ? await (await browser.newContext()).newPage()
        : await signIn(browser, account);
    const { shops } = paths.includes('/checkout')
      ? await (await page.request.get('/api/v1/cart')).json()
      : { shops: [] };
    const items = shops
      .flatMap((shop: { items: { variantId: string }[] }) => shop.items)
      .map((item: { variantId: string }) => item.variantId);
    await answerSlowly(page);
    for (const path of paths) {
      await page.goto(path === '/checkout' ? `/checkout?items=${items}` : path);
      const { total, moved } = await movement(page);
      expect.soft(total, `${path} moved: ${moved.join(' | ')}`).toBeLessThan(0.05);
    }
  });
}
