import { Browser, expect, Page, test } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

// Needs the whole system with the demo data of scripts/seed-demo.mjs. Every run adds its own product, so browsers
// can run at the same time and tests can be repeated.

const REALM = JSON.parse(
  readFileSync(join(__dirname, '../../docker/keycloak/realm-export.json'), 'utf8'),
) as { users: { username: string; credentials?: { value: string }[] }[] };
const PICTURE = join(__dirname, '../public/product-images/ceramic-mug.webp');

async function signIn(browser: Browser, username: string): Promise<Page> {
  const page = await (await browser.newContext()).newPage();
  await page.goto('/');
  await page.getByTestId('top-header').getByRole('button', { name: 'เข้าสู่ระบบ' }).click();
  await page.locator('#username').fill(username);
  const password = REALM.users.find((user) => user.username === username)?.credentials?.[0].value;
  await page.locator('#password').fill(password ?? '');
  await page.locator('#kc-login').click();
  await expect(
    page.getByTestId('top-header').getByRole('button', { name: 'ออกจากระบบ' }),
  ).toBeVisible();
  return page;
}

test('a product goes from the seller to the customer', async ({ browser }, testInfo) => {
  test.slow();
  const name = `E2E ${testInfo.project.name} ${Date.now()}`;

  const seller = await signIn(browser, 'seller1');
  await test.step('seller adds a product with a picture', async () => {
    await seller.goto('/seller/products/new');
    await seller.getByLabel('ชื่อสินค้า').fill(name);
    await seller.getByLabel('หมวดหมู่').selectOption({ index: 1 });
    await seller.getByLabel('รายละเอียด').fill('Created by the end-to-end test');
    await seller.getByLabel('รูปสินค้า').setInputFiles(PICTURE);
    await expect(seller.getByRole('img', { name })).toBeVisible();
    await seller.getByPlaceholder('SKU').fill(name.replaceAll(' ', '-'));
    await seller.getByPlaceholder('ราคา (บาท)').fill('125.50');
    await seller.getByRole('button', { name: 'บันทึกสินค้า' }).click();
    await expect(seller).toHaveURL('/seller');
  });

  await test.step('seller puts it in stock', async () => {
    const row = seller.getByRole('listitem').filter({ hasText: name });
    await row.getByRole('link', { name: 'สต็อก' }).click();
    await expect(seller).toHaveURL(/\/stock$/);
    const quantity = seller.getByLabel('จำนวนคงคลัง');
    // Inventory hears about new products through Kafka
    await expect(async () => {
      if (!(await quantity.isVisible())) {
        await seller.reload();
      }
      await expect(quantity).toBeVisible({ timeout: 2_000 });
    }).toPass({ timeout: 20_000 });
    await quantity.fill('3');
    await seller.getByRole('button', { name: 'บันทึก' }).click();
    await expect(seller.getByText('พร้อมขาย 3')).toBeVisible();
  });

  const customer = await signIn(browser, 'customer1');
  await test.step('customer puts money into the wallet', async () => {
    await customer.goto('/wallet');
    await customer.getByLabel('จำนวนเงิน (บาท)').fill('500');
    await customer.getByRole('button', { name: 'เติมเงิน' }).click();
    await expect(customer.getByText('เติมเงิน ฿500.00 เรียบร้อย')).toBeVisible();
  });

  await test.step('customer finds it and pays', async () => {
    await customer.goto(`/?q=${encodeURIComponent(name)}`);
    await customer.getByTestId('product-grid').getByRole('link', { name }).first().click();
    const picture = customer.getByRole('img', { name });
    await expect(picture).toHaveJSProperty('naturalWidth', 800);
    await customer.getByRole('button', { name: 'เพิ่มลงตะกร้า' }).click();
    const savedAddresses = customer.waitForResponse('**/api/v1/users/me/addresses');
    await customer.getByRole('link', { name: 'ดูตะกร้า' }).click();

    const item = customer.getByTestId('cart-item').filter({ hasText: name });
    await expect(item.getByRole('img', { name })).toBeVisible();
    // The demo customer has other things in the cart
    for (const other of await customer
      .getByTestId('cart-item')
      .filter({ hasNotText: name })
      .all()) {
      await other.getByRole('checkbox').uncheck();
    }
    if ((await (await savedAddresses).json()).length > 0) {
      await customer.getByRole('radio', { name: 'ส่งไปที่อยู่อื่น' }).check();
    }
    await customer.getByLabel('บันทึกที่อยู่นี้ไว้ใช้ครั้งต่อไป').uncheck();
    await customer.getByLabel('ชื่อผู้รับ').fill('E2E Customer');
    await customer.getByLabel('เบอร์โทรศัพท์').fill('0812345678');
    await customer.getByRole('textbox', { name: 'ที่อยู่' }).fill(`Address of ${name}`);
    await customer.getByRole('button', { name: 'สั่งซื้อ' }).click();
    await customer.getByRole('button', { name: 'จ่ายด้วยกระเป๋าเงิน' }).click({ timeout: 20_000 });
    await expect(customer.getByRole('heading', { name: /ชำระเงินเรียบร้อย/ })).toBeVisible({
      timeout: 20_000,
    });
  });

  let number = '';
  const orderOf = (page: Page) => page.getByTestId('order').filter({ hasText: name });
  await test.step('seller ships it', async () => {
    await seller.goto('/seller/orders');
    await expect(orderOf(seller)).toContainText(`Address of ${name}`);
    number = (await orderOf(seller).innerText()).match(/เลขที่\s+([0-9A-F]{8})/)![1];
    await orderOf(seller).getByRole('button', { name: 'ยืนยันว่าจัดส่งแล้ว' }).click();
    await expect(orderOf(seller)).toHaveCount(0);
  });

  await test.step('customer finds it by its number and receives it', async () => {
    await customer.goto('/orders');
    await customer
      .getByRole('navigation', { name: 'สถานะคำสั่งซื้อ' })
      .getByRole('button', { name: 'ยกเลิก' })
      .click();
    await expect(orderOf(customer)).toHaveCount(0);
    await customer.getByRole('searchbox', { name: 'เลขที่คำสั่งซื้อ' }).fill(`#${number}`);
    await customer.getByRole('button', { name: 'ค้นหา' }).click();
    await expect(customer.getByTestId('order')).toHaveCount(1);
    await expect(orderOf(customer).getByRole('img', { name })).toBeVisible();
    await orderOf(customer).getByRole('button', { name: 'ได้รับสินค้าแล้ว' }).click();
    await expect(orderOf(customer)).toContainText('สำเร็จ');
  });

  await test.step('seller is paid', async () => {
    const sale = seller.getByTestId('wallet-entry').filter({ hasText: `#${number}` });
    // The payment service hears about it through Kafka
    await expect(async () => {
      await seller.goto('/seller/earnings');
      await expect(sale).toContainText('หักค่าธรรมเนียมแล้ว ฿6.28', { timeout: 2_000 });
    }).toPass({ timeout: 20_000 });
  });
});

test('admin sees the failed events of every service', async ({ browser }) => {
  const admin = await signIn(browser, 'admin1');
  await admin.goto('/admin/dead-letters');
  const services = admin.locator('app-admin-dead-letters-page section');
  await expect(services).toHaveCount(5);
  for (const service of await services.all()) {
    await expect(service.getByRole('listitem').first()).toBeVisible();
  }
  await expect(admin.getByRole('alert')).toHaveCount(0);
});

test('admin finds a user and reads what admins did', async ({ browser }) => {
  const admin = await signIn(browser, 'admin1');
  await admin.goto('/admin/users');
  await admin.getByRole('searchbox').fill('CUSTOMER1@');
  await admin.getByRole('button', { name: 'ค้นหา' }).click();
  await expect(admin.getByText('พบ 1 บัญชี')).toBeVisible();
  await admin.goto('/admin/actions');
  await expect(admin.getByLabel('ประเภทของประวัติ')).toBeVisible();
  await expect(admin.getByText('กำลังโหลด')).toHaveCount(0);
  await expect(admin.getByRole('alert')).toHaveCount(0);
});

test('visitors cannot open the pages of members', async ({ page, request }) => {
  for (const path of [
    '/api/v1/orders',
    '/api/v1/admin/users',
    '/api/v1/admin/actions/user-service',
    '/api/v1/admin/dead-letters/order-service',
  ]) {
    expect((await request.get(path)).status()).toBe(401);
  }
  await page.goto('/admin/dead-letters');
  await expect(page.locator('app-admin-dead-letters-page')).toHaveCount(0);
});
