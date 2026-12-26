import { AxeBuilder } from '@axe-core/playwright';
import { expect, Page } from '@playwright/test';
import { signIn } from './sign-in';
import { test } from './test';

// Finds what a program can find of WCAG 2.2 A and AA, such as missing names and weak contrast. It does not replace
// trying the pages with a keyboard and a screen reader.

/** The rules look at the page, not at the browser: one wide and one narrow screen are enough. */
test.skip(({ browserName }) => browserName === 'firefox', 'Covered by the other browsers');

async function expectNoViolations(page: Page, path: string): Promise<void> {
  await page.goto(path);
  await expectNoViolationsHere(page, path);
}

async function expectNoViolationsHere(page: Page, path: string): Promise<void> {
  await expect(page.getByRole('heading').first()).toBeVisible();
  await expect(page.getByText('กำลังโหลด')).toHaveCount(0);
  // A button that is just being switched on has a weaker colour for a moment
  await page.waitForLoadState('networkidle');
  await page.evaluate(() =>
    Promise.allSettled(document.getAnimations().map((animation) => animation.finished)),
  );
  const { violations } = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    .analyze();
  // The dark mode changes nothing but colours
  await page.evaluate(() => {
    document.documentElement.dataset['theme'] = 'dark';
  });
  // Not all animations: what shows that something loads never ends. Safari keeps finished ones in the list, and draws no
  // new frame for them, which is why this asks by the clock
  await page.waitForFunction(
    () =>
      !document
        .getAnimations()
        .some((one) => one instanceof CSSTransition && one.playState === 'running'),
    undefined,
    { polling: 100 },
  );
  const dark = await new AxeBuilder({ page }).withRules(['color-contrast']).analyze();
  await page.evaluate(() => delete document.documentElement.dataset['theme']);
  const found = [...violations, ...dark.violations].flatMap(({ id, nodes }) =>
    nodes.map((node) => `${path}: ${id}: ${node.target.join(' ')}: ${node.failureSummary}`),
  );
  expect.soft(found).toEqual([]);
}

test('pages for everybody are accessible', async ({ page }) => {
  await expectNoViolations(page, '/');
  const product = page.getByTestId('product-grid').getByRole('link').first();
  await expectNoViolations(page, (await product.getAttribute('href'))!);
  const shop = page.locator('a[href^="/shops/"]').first();
  await expectNoViolations(page, (await shop.getAttribute('href'))!);
  await expectNoViolations(page, '/no-such-page');
});

test('a receipt is accessible', async ({ browser }) => {
  const page = await signIn(browser, 'customer1');
  await page.goto('/orders');
  const receipt = page.getByRole('link', { name: 'ใบเสร็จ' }).first();
  await expectNoViolations(page, (await receipt.getAttribute('href'))!);
  await expect(page.getByRole('heading', { name: 'ใบเสร็จรับเงิน' })).toBeVisible();
});

test('choosing coupons and confirming an order are accessible', async ({ browser }) => {
  const page = await signIn(browser, 'customer4');
  await page.goto('/products/canvas-tote');
  await page.getByRole('button', { name: 'ซื้อเลย' }).click();
  const row = page.getByTestId('open-coupons');
  // With the keyboard: Safari does not focus a button that is clicked
  await row.press('Enter');
  const sheet = page.getByRole('dialog', { name: 'คูปองส่วนลด' });
  await expect(sheet.getByTestId('member-quota')).toContainText('Gold');
  // The list has only what applies, so the first one always does
  await sheet.getByTestId('coupon-offer').getByRole('button').first().click();
  await expect(sheet.getByTestId('applied-coupon')).toHaveCount(1);
  await expect(sheet.getByTestId('removed-coupon')).toHaveCount(0);
  await expectNoViolationsHere(page, 'coupons');
  await page.keyboard.press('Escape');
  await expect(sheet).toBeHidden();
  await expect(row).toBeFocused();
  await expect(row).toContainText('−฿');

  await page.getByRole('button', { name: 'ยืนยันคำสั่งซื้อ' }).click();
  await expect(page.getByTestId('confirm-item')).toHaveCount(1);
  await expect(page.getByTestId('open-coupons')).toContainText('−฿');
  await expectNoViolationsHere(page, 'confirm');
  // Going back keeps the choice
  await page.goBack();
  await expect(page.getByTestId('open-coupons')).toContainText('−฿');
  await expect(page.getByRole('checkbox', { name: /^เลือก (?!ทุก)/, checked: true })).toHaveCount(1);
});

for (const [account, paths] of Object.entries({
  customer1: [
    '/cart',
    '/orders',
    '/membership',
    '/wallet',
    '/addresses',
    '/points',
    '/security',
    '/wishlist',
    '/coupons',
    '/following',
    '/staff-invitations',
    '/notifications',
    '/messages',
  ],
  seller1: [
    '/seller',
    '/seller/orders',
    '/seller/orders/ship',
    '/seller/tax-invoices',
    '/seller/shipping',
    '/seller/staff',
    '/seller/earnings',
    '/seller/coupons',
    '/seller/bundles',
    '/seller/shop',
    '/seller/reviews',
    '/seller/questions',
    '/seller/messages',
    '/seller/products/new',
    '/seller/products/csv',
    '/seller/products/table',
    '/seller/front',
  ],
  admin1: [
    '/admin/overview',
    '/admin/seller-applications',
    '/admin/mall',
    '/admin/users',
    '/admin/products',
    '/admin/categories',
    '/admin/orders',
    '/admin/returns',
    '/admin/content-reports',
    '/admin/chat-reports',
    '/admin/books',
    '/admin/coupons',
    '/admin/banners',
    '/admin/search',
    '/admin/actions',
    '/admin/dead-letters',
  ],
})) {
  test(`pages of ${account} are accessible`, async ({ browser }) => {
    test.slow();
    const page = await signIn(browser, account);
    for (const path of paths) {
      await expectNoViolations(page, path);
    }
  });
}
