import { Browser, expect, Page } from '@playwright/test';
import { createHmac } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const REALM = JSON.parse(
  readFileSync(join(__dirname, '../../docker/keycloak/realm-export.json'), 'utf8'),
) as {
  users: {
    username: string;
    credentials?: { type: string; value?: string; secretData?: string }[];
  }[];
};

/** What an authenticator app shows now. */
function totp(secret: string): string {
  const step = Buffer.alloc(8);
  step.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30_000)));
  const hash = createHmac('sha1', secret).update(step).digest();
  const code = hash.readUInt32BE(hash[19] & 15) & 0x7fffffff;
  return String(code % 1_000_000).padStart(6, '0');
}

/**
 * Opens a new browser context and signs in with a test account of the realm file, or one of the demo data: "seller2" has
 * the password of "seller1". Admins also need the code of the authenticator app in the realm file.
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
  const credentials = REALM.users.find((user) => user.username === first)?.credentials ?? [];
  await page
    .locator('#password')
    .fill(credentials.find(({ type }) => type === 'password')?.value ?? '');
  await page.locator('#kc-login').click();
  const app = credentials.find(({ type }) => type === 'otp');
  if (app?.secretData) {
    await page.locator('#otp').waitFor();
    await page.waitForLoadState();
    await page.locator('#otp').fill(totp((JSON.parse(app.secretData) as { value: string }).value));
    await page.locator('#kc-login').click();
  }
  await expect(
    page.getByTestId('top-header').getByRole('button', { name: 'ออกจากระบบ' }),
  ).toBeVisible();
  return page;
}
