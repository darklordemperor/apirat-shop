import { expect, test } from '@playwright/test';
import { join } from 'node:path';
import { signIn } from './sign-in';

// Its own seller, so the shipping fee can change while other tests buy from the shop of seller1.

const PICTURES = join(__dirname, '../public/product-images');

/** As the browser writes it into a field for date and time. */
function localTime(minutesFromNow: number): string {
  const moment = new Date(Date.now() + minutesFromNow * 60_000);
  return new Date(moment.getTime() - moment.getTimezoneOffset() * 60_000)
    .toISOString()
    .slice(0, 16);
}

test('a sale, further pictures, buying now, a receipt and hiding a product', async ({
  browser,
}, testInfo) => {
  test.slow();
  const name = `Sale ${testInfo.project.name} ${Date.now()}`;
  const seller = await signIn(browser, 'seller2');
  // The list of what is nearly sold out names it too, but without this link
  const row = seller
    .getByRole('listitem')
    .filter({ hasText: name, has: seller.getByRole('link', { name: 'สต็อก' }) });

  await test.step('seller adds a product on sale with two further pictures', async () => {
    await seller.goto('/seller/products/new');
    await seller.getByLabel('ชื่อสินค้า').fill(name);
    await seller.getByLabel('หมวดหมู่').selectOption({ index: 1 });
    await seller.getByLabel('รายละเอียด').fill('Created by the end-to-end test');
    await seller.getByLabel('รูปสินค้า').setInputFiles(join(PICTURES, 'ceramic-mug.webp'));
    await seller
      .getByLabel('เพิ่มรูปเพิ่มเติม')
      .setInputFiles(['ceramic-mug.webp', 'desk-lamp.webp'].map((file) => join(PICTURES, file)));
    await expect(seller.getByRole('button', { name: /ลบรูปเพิ่มเติมที่/ })).toHaveCount(2);
    await seller.getByPlaceholder('SKU').fill(name.replaceAll(' ', '-'));
    await seller.getByPlaceholder('ราคา (บาท)').fill('200');
    await seller.getByLabel('ลดราคาตามช่วงเวลา').check();
    await seller.getByLabel('เริ่มลดราคา').fill(localTime(-60));
    await seller.getByLabel('สิ้นสุด').fill(localTime(24 * 60));
    await seller.getByPlaceholder('ราคาลด (บาท)').fill('150');
    await seller.getByRole('button', { name: 'บันทึกสินค้า' }).click();
    await expect(seller).toHaveURL('/seller');
    await expect(row).toContainText('กำลังลดราคา');
  });

  await test.step('seller puts it in stock', async () => {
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
    await quantity.fill('5');
    await seller.getByRole('button', { name: 'บันทึก' }).click();
    await expect(seller.getByText('พร้อมขาย 5')).toBeVisible();
  });

  const customer = await signIn(browser, 'customer2');
  const card = customer.getByTestId('product-grid').getByRole('article').filter({ hasText: name });
  await test.step('customer sees the lower price and the pictures, and buys two right now', async () => {
    await customer.goto(`/?q=${encodeURIComponent(name)}`);
    await expect(card).toContainText('฿150.00');
    await expect(card).toContainText('฿200.00');
    // The small copy, made by the server
    const picture = card.getByRole('img', { name });
    await expect(picture).toHaveAttribute('src', /size=small$/);
    await expect(picture).toHaveJSProperty('naturalWidth', 400);
    await card.getByRole('link', { name }).first().click();
    await expect(customer.getByTestId('product-price')).toContainText('฿150.00');
    await expect(customer.getByTestId('gallery').getByRole('button')).toHaveCount(3);
    await customer.getByRole('button', { name: 'ดูรูปที่ 3' }).click();
    await expect(customer.getByRole('button', { name: 'ดูรูปที่ 3' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    await customer.getByLabel('จำนวน').fill('2');
    await customer.getByRole('button', { name: 'ซื้อเลย' }).click();
    await expect(customer).toHaveURL(/\/cart\?only=/);
    const items = customer.getByTestId('cart-item');
    await expect(items.filter({ hasText: name }).getByRole('checkbox')).toBeChecked();
    await expect(items.getByRole('checkbox', { checked: true })).toHaveCount(1);
    await expect(items.filter({ hasText: name })).toContainText('฿300.00');
  });

  let number = '';
  await test.step('customer pays and prints the receipt', async () => {
    const other = customer.getByRole('radio', { name: 'ส่งไปที่อยู่อื่น' });
    const recipient = customer.getByLabel('ชื่อผู้รับ');
    await expect(other.or(recipient).first()).toBeVisible();
    if (await other.isVisible()) {
      await other.check();
    }
    await customer.getByLabel('บันทึกที่อยู่นี้ไว้ใช้ครั้งต่อไป').uncheck();
    await recipient.fill('E2E Receipt');
    await customer.getByLabel('เบอร์โทรศัพท์').fill('0898765432');
    await customer.getByRole('textbox', { name: 'ที่อยู่' }).fill(`Address of ${name}`);
    await customer.getByRole('button', { name: 'สั่งซื้อ' }).click();
    await customer.getByRole('button', { name: 'ชำระเงินสำเร็จ' }).click({ timeout: 20_000 });
    await expect(customer.getByRole('heading', { name: /ชำระเงินเรียบร้อย/ })).toBeVisible({
      timeout: 20_000,
    });
    await customer.goto('/orders');
    const order = customer.getByTestId('order').filter({ hasText: name });
    await order.getByRole('link', { name: 'ใบเสร็จ' }).click();
    await expect(customer.getByRole('heading', { name: 'ใบเสร็จรับเงิน' })).toBeVisible();
    await expect(customer.getByRole('article')).toContainText('฿300.00');
    await customer.emulateMedia({ media: 'print' });
    await expect(customer.getByRole('button', { name: 'พิมพ์หรือบันทึก PDF' })).toBeHidden();
    await expect(customer.getByRole('banner')).toBeHidden();
    await customer.emulateMedia({ media: null });
    number = (await customer.getByRole('article').innerText()).match(/[0-9A-F]{8}/)![0];
  });

  await test.step('customer puts the same order into the cart again', async () => {
    await customer.getByRole('link', { name: '← คำสั่งซื้อของฉัน' }).click();
    const order = customer.getByTestId('order').filter({ hasText: name });
    await order.getByRole('button', { name: 'ซื้ออีกครั้ง' }).click();
    await expect(customer).toHaveURL(/\/cart\?only=/);
    await expect(
      customer.getByTestId('cart-item').filter({ hasText: name }).getByLabel('จำนวน'),
    ).toHaveValue('2');
  });

  await test.step('admin finds the order by the phone number and by its number', async () => {
    const admin = await signIn(browser, 'admin1');
    await admin.goto('/admin/orders');
    for (const text of ['089-876-5432', `#${number}`]) {
      await admin.getByRole('searchbox').fill(text);
      await admin.getByRole('button', { name: 'ค้นหา' }).click();
      const order = admin.getByTestId('order').filter({ hasText: name });
      await expect(order).toHaveCount(1);
      await expect(order).toContainText(`Address of ${name}`);
    }
  });

  await test.step('seller hides it', async () => {
    await seller.goto('/seller');
    await row.getByRole('button', { name: `ซ่อน ${name}` }).click();
    await expect(row).toContainText('ซ่อนอยู่');
    await customer.goto(`/?q=${encodeURIComponent(name)}`);
    await expect(customer.getByText('ไม่พบสินค้า').first()).toBeVisible();
    await expect(card).toHaveCount(0);
  });
});

test('a shop sends for free from its amount', async ({ browser }, testInfo) => {
  test.skip(
    testInfo.project.name !== 'chromium-desktop',
    'Changes the shop itself, so one browser does it',
  );
  const seller = await signIn(browser, 'seller2');
  await seller.goto('/seller');
  const amount = seller.getByLabel('ส่งฟรีเมื่อซื้อครบ (บาท)');
  await amount.fill('999999');
  await seller.getByRole('button', { name: 'บันทึก', exact: true }).click();
  await expect(seller.getByText('บันทึกค่าจัดส่งแล้ว')).toBeVisible();
  await seller.reload();
  await expect(amount).toHaveValue('999999');
  await amount.clear();
  await seller.getByRole('button', { name: 'บันทึก', exact: true }).click();
  await expect(seller.getByText('บันทึกค่าจัดส่งแล้ว')).toBeVisible();
  await seller.reload();
  await expect(amount).toHaveValue('');
});
