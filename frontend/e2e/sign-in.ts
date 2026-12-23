import { Browser, expect, Page } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const REALM = JSON.parse(
  readFileSync(join(__dirname, '../../docker/keycloak/realm-export.json'), 'utf8'),
) as { users: { username: string; credentials?: { value: string }[] }[] };

/**
 * Opens a new browser context and signs in with a test account of the realm file, or one of the demo data: "seller2" has
 * the password of "seller1".
 */
export async function signIn(browser: Browser, username: string): Promise<Page> {
  const page = await (await browser.newContext()).newPage();
  await page.goto('/');
  await page.getByTestId('top-header').getByRole('button', { name: 'เข้าสู่ระบบ' }).click();
  // The page puts the cursor into the first field when it is loaded, also while a test types into the second one
  await page.locator('#kc-login').waitFor();
  await page.waitForLoadState();
  await page.locator('#username').fill(username);
  const first = `${username.replace(/\d/g, '')}1`;
  const password = REALM.users.find((user) => user.username === first)?.credentials?.[0].value;
  await page.locator('#password').fill(password ?? '');
  await page.locator('#kc-login').click();
  await expect(
    page.getByTestId('top-header').getByRole('button', { name: 'ออกจากระบบ' }),
  ).toBeVisible();
  return page;
}
