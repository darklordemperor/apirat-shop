import { APIRequestContext, expect, Page } from '@playwright/test';
import { createHmac } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { newestMail } from './mail';
import { test } from './test';

/** The link in the newest email with this subject. */
async function linkFrom(request: APIRequestContext, email: string, subject: string) {
  return (await newestMail(request, email, `subject:"${subject}"`)).match(/https?:\/\/\S+/)![0];
}

async function openLogin(page: Page) {
  await page.goto('/');
  await page.getByTestId('top-header').getByRole('button', { name: 'เข้าสู่ระบบ' }).click();
}

const submit = (page: Page) => page.locator('input[type=submit], button[type=submit]').first();

async function choosePassword(page: Page, password: string) {
  // While the page loads, it can still lose what is typed
  await page.locator('#password-new').waitFor();
  await page.waitForLoadState();
  await page.locator('#password-new').fill(password);
  await page.locator('#password-confirm').fill(password);
  await submit(page).click();
}

const signedIn = (page: Page) =>
  expect(page.getByTestId('top-header').getByRole('button', { name: 'ออกจากระบบ' })).toBeVisible();

/** Fills in the form for a new account, up to the page that asks for a password. */
async function register(page: Page, request: APIRequestContext, username: string) {
  const email = `${username}@apirat.local`;
  await openLogin(page);
  await page.getByRole('link', { name: 'สมัครสมาชิก' }).click();
  await page.locator('#username').fill(username);
  await page.locator('#email').fill(email);
  await page.locator('#firstName').fill('End');
  await page.locator('#lastName').fill('Toend');
  await submit(page).click();
  await expect(page.getByRole('heading', { name: 'การยืนยันอีเมล' })).toBeVisible();
  await page.goto(await linkFrom(request, email, 'ตรวจสอบอีเมล'));
}

/** What an authenticator app shows for a secret (RFC 6238), some steps of 30 seconds from now. */
function codeOf(secret: string, steps = 0): string {
  const bits = [...secret.replace(/\s/g, '')]
    .map((letter) =>
      'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(letter).toString(2).padStart(5, '0'),
    )
    .join('');
  const key = Buffer.from(bits.match(/.{8}/g)!.map((byte) => parseInt(byte, 2)));
  const time = Buffer.alloc(8);
  time.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30_000) + steps));
  const hash = createHmac('sha1', key).update(time).digest();
  const number = hash.readUInt32BE(hash.at(-1)! & 15) & 0x7fffffff;
  return String(number % 1_000_000).padStart(6, '0');
}

/** From the page about security and back to it. Returns the secret of the app. */
async function turnOnSecondStep(page: Page): Promise<string> {
  await page.getByRole('button', { name: 'เปิดการยืนยันสองขั้น' }).click();
  await page.locator('#mode-manual').click();
  const secret = await page.locator('#kc-totp-secret-key').innerText();
  await page.locator('#totp').fill(codeOf(secret));
  await page.locator('#userLabel').fill('Test phone');
  await page.locator('#saveTOTPBtn').click();
  await expect(page).toHaveURL('/security');
  await expect(page.getByTestId('two-step-state')).toContainText('เปิดอยู่');
  return secret;
}

test('a new customer confirms the email address and later replaces a forgotten password', async ({
  browser,
  request,
}, testInfo) => {
  test.slow();
  const username = `e2e-${testInfo.project.name.replace(/\W/g, '')}-${Date.now()}`.toLowerCase();
  const email = `${username}@apirat.local`;
  const page = await (await browser.newContext()).newPage();

  await test.step('the account works after the email was confirmed', async () => {
    await register(page, request, username);
    await choosePassword(page, 'short1');
    await expect(page.getByText(/ความยาวขั้นต่ำ 8/)).toBeVisible();
    await choosePassword(page, crypto.randomUUID());
    await signedIn(page);
  });

  await test.step('the forgotten password is replaced', async () => {
    const other = await (await browser.newContext()).newPage();
    await openLogin(other);
    await other.getByRole('link', { name: /ลืมรหัสผ่าน/ }).click();
    await other.locator('#username').fill(email);
    await submit(other).click();
    await other.goto(await linkFrom(request, email, 'รีเซ็ตรหัสผ่าน'));
    await choosePassword(other, crypto.randomUUID());
    await signedIn(other);
  });
});

test('a customer turns the second step on, takes the data along and leaves', async ({
  browser,
  request,
}, testInfo) => {
  test.slow();
  const username =
    `e2e-2fa-${testInfo.project.name.replace(/\W/g, '')}-${Date.now()}`.toLowerCase();
  const password = crypto.randomUUID();
  const page = await (await browser.newContext()).newPage();
  const enter = async (to: Page) => {
    await openLogin(to);
    await to.locator('#kc-login').waitFor();
    await to.waitForLoadState();
    await to.locator('#username').fill(username);
    await to.locator('#password').fill(password);
    await to.locator('#kc-login').click();
  };
  await register(page, request, username);
  await choosePassword(page, password);
  await signedIn(page);
  let secret = '';

  await test.step('the second step is set up with an app', async () => {
    await page.goto('/security');
    await expect(page.getByTestId('two-step-state')).toContainText('ปิดอยู่');
    secret = await turnOnSecondStep(page);
    await expect(page.getByText('Test phone')).toBeVisible();
  });

  const other = await (await browser.newContext()).newPage();
  await test.step('the password alone does not sign in any more', async () => {
    await enter(other);
    await other.locator('#otp').fill('000000');
    await submit(other).click();
    await expect(other.locator('#otp')).toBeVisible();
    // Every code works once, so not the one from above
    await other.locator('#otp').fill(codeOf(secret, 1));
    await submit(other).click();
    await signedIn(other);
  });

  await test.step('it is turned off again', async () => {
    await other.goto('/security');
    await other.getByRole('button', { name: 'ลบ Test phone' }).click();
    await submit(other).click();
    await expect(other).toHaveURL('/security');
    await expect(other.getByTestId('two-step-state')).toContainText('ปิดอยู่');
  });

  await test.step('the data comes as a file, and the account goes', async () => {
    const downloading = other.waitForEvent('download');
    await other.getByRole('button', { name: 'ดาวน์โหลดข้อมูลของฉัน' }).click();
    const data = readFileSync(await (await downloading).path(), 'utf8');
    expect(data).toContain(`${username}@apirat.local`);

    await other.getByRole('button', { name: 'ลบบัญชีของฉัน' }).click();
    await other.getByLabel(/เพื่อยืนยัน/).fill('somebody-else');
    await other.getByRole('button', { name: 'ลบบัญชีถาวร' }).click();
    await expect(other.getByRole('alert')).toHaveText('ชื่อผู้ใช้ไม่ตรงกับบัญชีนี้');
    await other.getByLabel(/เพื่อยืนยัน/).fill(username);
    await other.getByRole('button', { name: 'ลบบัญชีถาวร' }).click();
    await expect(
      other.getByTestId('top-header').getByRole('button', { name: 'เข้าสู่ระบบ' }),
    ).toBeVisible({ timeout: 15_000 });
    const last = await (await browser.newContext()).newPage();
    await enter(last);
    await expect(last.getByText(/ถ้าลองผิดหลายครั้ง กรุณารอสักครู่/)).toBeVisible();
  });
});

test('a passkey works instead of the password', async ({
  browser,
  browserName,
  request,
}, testInfo) => {
  test.skip(browserName !== 'chromium', 'Only Chromium can pretend to have a fingerprint reader');
  test.slow();
  const username =
    `e2e-key-${testInfo.project.name.replace(/\W/g, '')}-${Date.now()}`.toLowerCase();
  const page = await (await browser.newContext()).newPage();
  const passkeys = page.getByTestId('passkeys');
  const device = await page.context().newCDPSession(page);
  await device.send('WebAuthn.enable');
  await device.send('WebAuthn.addVirtualAuthenticator', {
    options: {
      protocol: 'ctap2',
      transport: 'internal',
      hasResidentKey: true,
      hasUserVerification: true,
      isUserVerified: true,
    },
  });
  page.on('dialog', (dialog) => dialog.accept('Test laptop'));
  await register(page, request, username);
  await choosePassword(page, crypto.randomUUID());
  await signedIn(page);

  await test.step('it is added', async () => {
    await page.goto('/security');
    await passkeys.getByRole('button', { name: 'เพิ่มพาสคีย์' }).click();
    // The button does nothing until the script of the page is there
    await page.locator('#registerWebAuthn').waitFor();
    await page.waitForLoadState();
    await page.locator('#registerWebAuthn').click();
    await expect(page).toHaveURL('/security');
    await expect(passkeys.getByText('Test laptop')).toBeVisible();
    // It is no second step: the password works as before
    await expect(page.getByTestId('two-step-state')).toContainText('ปิดอยู่');
  });

  await test.step('it signs in without the password and the code of the app', async () => {
    await turnOnSecondStep(page);
    const header = page.getByTestId('top-header');
    await header.getByRole('button', { name: 'ออกจากระบบ' }).click();
    await expect(header.getByRole('button', { name: 'เข้าสู่ระบบ' })).toBeVisible();
    // The browser offers the passkey right in the field for the name, and this device takes it at once. A person who
    // does not see that has a button.
    const answer = page.waitForRequest(
      (sent) => sent.method() === 'POST' && sent.url().includes('/login-actions/authenticate'),
    );
    await openLogin(page);
    expect((await answer).postData()).toContain('credentialId=');
    await signedIn(page);
  });

  await test.step('it is deleted', async () => {
    await page.goto('/security');
    await passkeys.getByRole('button', { name: 'ลบ Test laptop' }).click();
    await submit(page).click();
    await expect(page).toHaveURL('/security');
    await expect(passkeys.getByText('Test laptop')).toBeHidden();
  });
});

test('a wrong password tells nothing about the account', async ({ page }) => {
  await openLogin(page);
  await page.locator('#username').fill('nobody');
  await page.locator('#password').fill(crypto.randomUUID());
  await page.locator('#kc-login').click();
  await expect(page.getByText(/ถ้าลองผิดหลายครั้ง กรุณารอสักครู่/)).toBeVisible();
});
