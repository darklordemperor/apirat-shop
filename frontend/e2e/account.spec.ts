import { APIRequestContext, expect, Page, test } from '@playwright/test';

// Emails of the development system end up in Mailpit instead of a real mailbox.
const MAILPIT = process.env['MAILPIT_URL'] ?? 'http://localhost:8025';

/** The link in the newest email with this subject; emails arrive a moment after the page says so. */
async function linkFrom(request: APIRequestContext, email: string, subject: string) {
  let link = '';
  await expect(async () => {
    const query = encodeURIComponent(`to:"${email}" subject:"${subject}"`);
    const found = await (await request.get(`${MAILPIT}/api/v1/search?query=${query}`)).json();
    const mail = await (
      await request.get(`${MAILPIT}/api/v1/message/${found.messages[0].ID}`)
    ).json();
    link = mail.Text.match(/https?:\/\/\S+/)[0];
  }).toPass({ timeout: 20_000 });
  return link;
}

async function openLogin(page: Page) {
  await page.goto('/');
  await page.getByTestId('top-header').getByRole('button', { name: 'เข้าสู่ระบบ' }).click();
}

const submit = (page: Page) => page.locator('input[type=submit], button[type=submit]').first();

async function choosePassword(page: Page, password: string) {
  await page.locator('#password-new').fill(password);
  await page.locator('#password-confirm').fill(password);
  await submit(page).click();
}

const signedIn = (page: Page) =>
  expect(page.getByTestId('top-header').getByRole('button', { name: 'ออกจากระบบ' })).toBeVisible();

test('a new customer confirms the email address and later replaces a forgotten password', async ({
  browser,
  request,
}, testInfo) => {
  test.slow();
  const username = `e2e-${testInfo.project.name.replace(/\W/g, '')}-${Date.now()}`.toLowerCase();
  const email = `${username}@apirat.local`;
  const page = await (await browser.newContext()).newPage();

  await test.step('the account works after the email was confirmed', async () => {
    await openLogin(page);
    await page.getByRole('link', { name: 'สมัครสมาชิก' }).click();
    await page.locator('#username').fill(username);
    await page.locator('#email').fill(email);
    await page.locator('#firstName').fill('End');
    await page.locator('#lastName').fill('Toend');
    await submit(page).click();
    await expect(page.getByRole('heading', { name: 'การยืนยันอีเมล' })).toBeVisible();

    await page.goto(await linkFrom(request, email, 'ตรวจสอบอีเมล'));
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

test('a wrong password tells nothing about the account', async ({ page }) => {
  await openLogin(page);
  await page.locator('#username').fill('nobody');
  await page.locator('#password').fill(crypto.randomUUID());
  await page.locator('#kc-login').click();
  await expect(page.getByText(/ถ้าลองผิดหลายครั้ง กรุณารอสักครู่/)).toBeVisible();
});
