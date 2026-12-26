import { expect } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { newestMail } from './mail';
import { signIn } from './sign-in';
import { test } from './test';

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
      .getByLabel('+ เพิ่มรูป')
      .setInputFiles(['ceramic-mug.webp', 'desk-lamp.webp'].map((file) => join(PICTURES, file)));
    await expect(seller.getByRole('button', { name: /ลบรูปที่/ })).toHaveCount(2);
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
    await seller.getByRole('button', { name: 'บันทึก', exact: true }).click();
    await expect(seller.getByText('พร้อมขาย 5')).toBeVisible();
  });

  await test.step('seller sells two of them for less', async () => {
    await seller.goto('/seller/bundles');
    await seller.getByLabel('ชื่อที่ลูกค้าเห็น').fill(`Two ${name}`);
    await seller.getByLabel('หมดอายุ').fill(localTime(120));
    await seller.getByLabel('ค้นหาสินค้าของร้าน').fill(name);
    await seller.getByLabel('ค้นหาสินค้าของร้าน').press('Enter');
    await seller.getByRole('button', { name: `เลือก ${name}`, exact: true }).click();
    await expect(seller.getByTestId('picked-products')).toContainText(name);
    await seller.getByRole('button', { name: 'สร้างโปรโมชัน' }).click();
    await expect(
      seller.getByTestId('managed-bundle').filter({ hasText: `Two ${name}` }),
    ).toContainText('ซื้อ 2 ชิ้นขึ้นไป ลด 10%');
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
    await expect(customer.getByTestId('bundles')).toContainText('ซื้อ 2 ชิ้นขึ้นไป ลด 10%');
    await customer.getByLabel('จำนวน').fill('2');
    await customer.getByRole('button', { name: 'ซื้อเลย' }).click();
    await expect(customer).toHaveURL(/\/cart\?only=/);
    const items = customer.getByTestId('cart-item');
    await expect(items.filter({ hasText: name }).getByRole('checkbox')).toBeChecked();
    await expect(items.getByRole('checkbox', { checked: true })).toHaveCount(1);
    await expect(items.filter({ hasText: name })).toContainText('฿300.00');
    await expect(customer.getByTestId('cart-total')).toContainText('฿270.00');
    await customer.getByRole('button', { name: 'ยืนยันคำสั่งซื้อ' }).click();
    await expect(customer.getByTestId('applied-bundle')).toContainText(`Two ${name}`);
    await expect(customer.getByText('−฿30.00')).toBeVisible();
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
    await customer.getByLabel('รหัสไปรษณีย์').fill('10110');
    await customer.getByRole('radio', { name: 'เลือกตอนชำระเงิน' }).check();
    await customer.getByRole('button', { name: 'ยืนยันสั่งซื้อ' }).click();
    await customer.getByRole('button', { name: 'ชำระเงินสำเร็จ' }).click({ timeout: 20_000 });
    await expect(customer.getByRole('heading', { name: /ชำระเงินเรียบร้อย/ })).toBeVisible({
      timeout: 20_000,
    });
    await customer.goto('/orders');
    const order = customer.getByTestId('order').filter({ hasText: name });
    await order.getByRole('link', { name: 'ใบเสร็จ' }).click();
    await expect(customer.getByRole('heading', { name: 'ใบเสร็จรับเงิน' })).toBeVisible();
    await expect(customer.getByRole('article')).toContainText('โปรโมชัน −฿30.00');
    await expect(customer.getByRole('article')).toContainText('฿270.00');
    await customer.emulateMedia({ media: 'print' });
    await expect(customer.getByRole('button', { name: 'พิมพ์หรือบันทึก PDF' })).toBeHidden();
    await expect(customer.getByRole('banner')).toBeHidden();
    await customer.emulateMedia({ media: null });
    number = (await customer.getByRole('article').innerText()).match(/[0-9A-F]{8}/)![0];
  });

  await test.step('customer gets an email about it', async () => {
    const mail = await newestMail(customer.request, 'customer2@', `"${name}"`);
    expect(mail).toContain('ยอดเงิน: ฿');
  });

  await test.step('seller sees that it was looked at and bought', async () => {
    // The customer above does not always count: in another test they work for a shop at the same time
    const visitor = await (await browser.newContext()).newPage();
    await visitor.goto(`/?q=${encodeURIComponent(name)}`);
    const counted = visitor.waitForResponse(/\/views$/);
    await visitor.getByTestId('product-grid').getByRole('link', { name }).first().click();
    expect((await counted).status()).toBe(204);
    await seller.goto('/seller');
    await seller.getByText('การดู ใส่ตะกร้า และซื้อสินค้า').click();
    await expect(seller.getByTestId('interest-total')).toContainText('ใส่ตะกร้า');
    const row = seller.getByTestId('interest-row').filter({ hasText: name });
    await expect(row.getByRole('cell').nth(1)).toHaveText(/^[1-9]/);
    await expect(row.getByRole('cell').nth(3)).toHaveText('1');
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
    // The panels above the products push them down as they arrive
    await seller.waitForLoadState('networkidle');
    await row.getByRole('button', { name: `ซ่อน ${name}` }).click();
    await expect(row).toContainText('ซ่อนอยู่');
    await customer.goto(`/?q=${encodeURIComponent(name)}`);
    // Products with names that look like it may take its place
    await expect(customer.getByText(/ไม่พบ/).first()).toBeVisible();
    await expect(card).toHaveCount(0);
  });
});

test('many products with one file, and a chat about one of them', async ({ browser }, testInfo) => {
  test.slow();
  const name = `CSV ${testInfo.project.name} ${Date.now()}`;
  const seller = await signIn(browser, 'seller2');
  const file = (text: string) => ({
    name: 'products.csv',
    mimeType: 'text/csv',
    buffer: Buffer.from(text),
  });
  const upload = async (text: string) => {
    await seller.goto('/seller/products/csv');
    await seller.getByLabel('ไฟล์ CSV').setInputFiles(file(text));
    await seller.getByRole('button', { name: 'อัปโหลด' }).click();
  };
  const result = seller.getByTestId('import-result');

  await test.step('seller adds a product with two variants and hears of a mistake', async () => {
    const category = await seller.request.get('/api/v1/categories');
    const { name: known } = (await category.json())[0];
    await upload(
      'name,description,category,option1_name,option1_value,sku,price,opening_stock\r\n' +
        `${name},"Soft, warm",${known},Size,M,${name}-M,100,4\r\n` +
        `${name},,,Size,L,${name}-L,120,\r\n` +
        `${name} wrong,x,Nowhere,,,${name}-X,1,\r\n`,
    );
    await expect(result).toContainText('เพิ่มใหม่ 1');
    await expect(seller.getByRole('list', { name: 'สินค้าที่ไม่ได้บันทึก' })).toContainText('ไม่มีหมวดหมู่ชื่อนี้');
  });

  await test.step('seller changes a price in the downloaded file', async () => {
    const downloading = seller.waitForEvent('download');
    await seller.getByRole('link', { name: 'ดาวน์โหลด products.csv' }).click();
    const rows = readFileSync(await (await downloading).path(), 'utf8').split('\r\n');
    const own = rows.filter((row) => row.includes(name));
    expect(own).toHaveLength(2);
    await upload([rows[0], ...own].join('\r\n').replace('120.00', '110'));
    await expect(result).toContainText('แก้ไข 1');
  });

  const customer = await signIn(browser, 'customer2');
  await test.step('customer asks about it', async () => {
    await customer.goto(`/?q=${encodeURIComponent(name)}`);
    await customer.getByTestId('product-grid').getByRole('link', { name }).first().click();
    await expect(customer.getByText('เหลือ 4 ชิ้น')).toBeVisible();
    await customer.getByRole('link', { name: 'ถามร้านเกี่ยวกับสินค้านี้' }).click();
    await expect(customer.getByText(`ถามเกี่ยวกับ: ${name}`)).toBeVisible();
    await customer.getByLabel('ข้อความถึงร้าน').fill(`How long is ${name}?`);
    await customer.getByRole('button', { name: 'ส่ง', exact: true }).click();
    await expect(
      customer.getByTestId('chat-message').filter({ hasText: `How long is ${name}?` }),
    ).toContainText(`${name}`);
  });

  await test.step('seller answers, and the customer sees it without doing anything', async () => {
    await seller.goto('/seller/messages');
    await seller.getByTestId('conversation').filter({ hasText: 'customer2' }).click();
    // The list of chats has the text too, but phones hide it once a chat is open
    await expect(
      seller.getByTestId('chat-message').filter({ hasText: `How long is ${name}?` }),
    ).toBeVisible();
    // A saved answer goes into the field, where it can still be changed
    await seller.getByRole('button', { name: 'ข้อความตอบด่วน' }).click();
    const saved = seller.getByTestId('quick-reply').first();
    const text = await saved.innerText();
    await saved.click();
    await expect(seller.getByLabel('ข้อความถึงลูกค้า')).toHaveValue(text);
    await seller.getByLabel('ข้อความถึงลูกค้า').fill(`${name} is 70 cm`);
    await seller.getByRole('button', { name: 'ส่ง', exact: true }).click();
    await expect(
      customer.getByTestId('chat-message').filter({ hasText: `${name} is 70 cm` }),
    ).toBeVisible({ timeout: 10_000 });
  });

  await test.step('customer reports the chat, and an admin reads it', async () => {
    await customer.getByRole('button', { name: 'รายงานแชต' }).click();
    await customer.getByLabel('เหตุผล').fill(`Report ${name}`);
    await customer.getByRole('button', { name: 'ส่งรายงาน' }).click();
    await expect(customer.getByText('รายงานแล้ว รอผู้ดูแลระบบ')).toBeVisible();
    const admin = await signIn(browser, 'admin1');
    await admin.goto('/admin/chat-reports');
    const report = admin.getByTestId('chat-report').filter({ hasText: `Report ${name}` });
    await report.getByRole('button', { name: 'อ่านแชต' }).click();
    await expect(report.getByText(`${name} is 70 cm`)).toBeVisible();
    await report.getByRole('button', { name: 'ไม่มีปัญหา' }).click();
    await report.getByLabel('เหตุผล').fill('Nothing wrong');
    await report.getByRole('button', { name: 'ยกคำรายงาน' }).click();
    await expect(report).toHaveCount(0);
  });
});

test('a shop sends for free from its amount', async ({ browser }, testInfo) => {
  test.skip(
    testInfo.project.name !== 'chromium-desktop',
    'Changes the shop itself, so one browser does it',
  );
  const seller = await signIn(browser, 'seller2');
  await seller.goto('/seller/shipping');
  const amount = seller.getByLabel('ส่งฟรีเมื่อซื้อครบ (บาท)');
  await amount.fill('999999');
  await seller.getByRole('button', { name: 'บันทึก', exact: true }).click();
  await expect(seller.getByText('บันทึกการจัดส่งแล้ว')).toBeVisible();
  await seller.reload();
  await expect(amount).toHaveValue('999999');
  await amount.clear();
  await seller.getByRole('button', { name: 'บันทึก', exact: true }).click();
  await expect(seller.getByText('บันทึกการจัดส่งแล้ว')).toBeVisible();
  await seller.reload();
  await expect(amount).toHaveValue('');
});

test('nobody can order while a shop is on holiday', async ({ browser }, testInfo) => {
  test.skip(
    testInfo.project.name !== 'chromium-desktop',
    'Changes the shop itself, so one browser does it',
  );
  const seller = await signIn(browser, 'seller4');
  await seller.goto('/seller/shop');
  const form = seller.getByTestId('holiday-form');
  await form
    .getByLabel('เปิดอีกครั้งวันที่')
    .fill(new Date(Date.now() + 5 * 86_400_000).toISOString().slice(0, 10));
  await form.getByRole('button', { name: 'บันทึกวันหยุด' }).click();
  const open = form.getByRole('button', { name: 'เปิดร้านตอนนี้' });
  await expect(open).toBeVisible();

  const visitor = await (await browser.newContext()).newPage();
  await seller.getByRole('link', { name: 'ดูหน้าร้านที่ลูกค้าเห็น' }).click();
  await seller.waitForURL('/shops/*');
  await visitor.goto(seller.url());
  await expect(visitor.getByTestId('shop-closed')).toBeVisible();
  await visitor.getByTestId('product-grid').getByRole('link').first().click();
  await visitor.waitForURL('/products/*');
  await expect(visitor.getByTestId('shop-closed')).toBeVisible();
  await expect(visitor.getByRole('button', { name: 'ซื้อเลย' })).toBeDisabled();

  await seller.goto('/seller/shop');
  await open.click();
  await expect(open).toBeHidden();
  await visitor.reload();
  await expect(visitor.getByTestId('shop-closed')).toBeHidden();
});

test('a product is ordered before the shop has it', async ({ browser }, testInfo) => {
  test.slow();
  const name = `Early ${testInfo.project.name} ${Date.now()}`;
  const seller = await signIn(browser, 'seller2');
  await seller.goto('/seller/products/new');
  await seller.getByLabel('ชื่อสินค้า').fill(name);
  await seller.getByLabel('หมวดหมู่').selectOption({ index: 1 });
  await seller.getByLabel('รายละเอียด').fill('Created by the end-to-end test');
  await seller.getByPlaceholder('SKU').fill(name.replaceAll(' ', '-'));
  await seller.getByPlaceholder('ราคา (บาท)').fill('200');
  await seller.getByLabel('เปิดให้สั่งจองก่อนของมา').check();
  await seller.getByLabel('วันที่เริ่มส่ง').fill(localTime(20 * 24 * 60).slice(0, 10));
  await seller.getByRole('button', { name: 'บันทึกสินค้า' }).click();
  await expect(seller).toHaveURL('/seller');

  await seller
    .getByRole('listitem')
    .filter({ hasText: name })
    .getByRole('link', { name: 'สต็อก' })
    .first()
    .click();
  await expect(seller.getByTestId('preorder')).toBeVisible();
  const quantity = seller.getByLabel('จำนวนคงคลัง');
  await expect(async () => {
    if (!(await quantity.isVisible())) {
      await seller.reload();
    }
    await expect(quantity).toBeVisible({ timeout: 2_000 });
  }).toPass({ timeout: 20_000 });
  await quantity.fill('3');
  await seller.getByRole('button', { name: 'บันทึก', exact: true }).click();
  await expect(seller.getByText('พร้อมขาย 3')).toBeVisible();

  const customer = await signIn(browser, 'customer4');
  await customer.goto(`/?q=${encodeURIComponent(name)}`);
  const card = customer.getByTestId('product-grid').getByRole('article').filter({ hasText: name });
  await expect(card.getByTestId('preorder')).toBeVisible();
  await card.getByRole('link', { name }).click();
  await expect(customer.getByTestId('preorder')).toContainText('ร้านเริ่มส่ง');
  await expect(customer.getByText('รับจองอีก 3 ชิ้น')).toBeVisible();
  await customer.getByRole('button', { name: 'เพิ่มลงตะกร้า' }).click();
  await expect(customer.getByText('เพิ่มลงตะกร้าแล้ว')).toBeVisible();
  await customer.goto('/cart');
  const line = customer.getByTestId('cart-item').filter({ hasText: name });
  await expect(line).toContainText('ร้านเริ่มส่ง');

  // Something of the same shop that is there can come first
  await customer.goto('/products/canvas-tote');
  await customer.getByRole('button', { name: 'เพิ่มลงตะกร้า' }).click();
  await expect(customer.getByText('เพิ่มลงตะกร้าแล้ว')).toBeVisible();
  await customer.goto('/cart');
  const shopName = await customer
    .getByTestId('cart-shop')
    .filter({ hasText: name })
    .getByRole('heading')
    .innerText();
  await customer.getByRole('button', { name: 'ยืนยันคำสั่งซื้อ' }).click();
  const shop = customer
    .getByTestId('confirm-shipping')
    .filter({ hasText: shopName.replace(/\s*Mall$/, '') });
  const apart = shop.getByTestId('send-apart').getByRole('checkbox');
  await expect(shop.getByTestId('ships-on')).toContainText('พร้อมกัน');
  await apart.click();
  await expect(shop.getByTestId('ships-on')).toContainText('ส่งก่อน');
  await expect(apart).toBeChecked();

  await customer.getByRole('link', { name: '← แก้ไขตะกร้า' }).click();
  await line.getByRole('button', { name: 'ลบ' }).click();
  await expect(line).toBeHidden();
});

/** The projects run at the same time, and a person can work for only one shop. */
const HELPERS: Record<string, string> = {
  'chromium-desktop': 'customer2',
  'mobile-safari': 'customer3',
  'firefox-desktop': 'customer4',
};

test('a customer follows a shop and helps in it', async ({ browser }, testInfo) => {
  test.slow();
  const username = HELPERS[testInfo.project.name];
  const seller = await signIn(browser, 'seller3');
  const helper = await signIn(browser, username);
  const { id, name } = await (await seller.request.get('/api/v1/seller/shop')).json();
  seller.on('dialog', (dialog) => dialog.accept());

  await test.step('follow', async () => {
    const shops = helper.getByRole('main').getByRole('link', { name });
    await helper.goto(`/shops/${id}`);
    const button = helper.getByRole('button', { name: /ติดตาม/ });
    // The demo data follows some shops already
    const followed = await (await helper.request.get('/api/v1/followed-shops')).json();
    const follows = followed.some((shop: { id: string }) => shop.id === id);
    await expect(button).toHaveAttribute('aria-pressed', String(follows));
    if (follows) {
      await button.click();
    }
    await expect(button).toContainText('+ ติดตาม');
    const saved = helper.waitForResponse(
      (response) =>
        response.url().includes('/followed-shops/') && response.request().method() === 'PUT',
    );
    await button.click();
    expect((await saved).ok()).toBe(true);
    await expect(button).toContainText('กำลังติดตาม');
    await helper.goto('/following');
    await expect(shops.first()).toBeVisible();
  });

  await test.step('invite', async () => {
    await seller.goto('/seller/staff');
    await expect(seller.getByText('กำลังโหลด')).toHaveCount(0);
    // Left behind by a run that was interrupted
    const old = seller.getByRole('button', { name: `นำออก ${username}` });
    if (await old.isVisible()) {
      await old.click();
      await expect(old).toHaveCount(0);
    }
    await seller.getByLabel('ชื่อผู้ใช้').fill(username);
    await seller.getByRole('checkbox', { name: /สินค้าและสต็อก/ }).check();
    await seller.getByRole('button', { name: 'ส่งคำเชิญ' }).click();
    await expect(seller.getByRole('listitem').filter({ hasText: username })).toContainText(
      'รอตอบรับ',
    );
  });

  await test.step('work', async () => {
    await helper.goto('/staff-invitations');
    await helper.getByRole('button', { name: 'รับคำเชิญ' }).click();
    await helper.getByRole('link', { name: 'ไปที่ร้าน' }).click();
    await expect(helper.getByRole('heading', { name })).toBeVisible();
    await expect(helper.getByRole('link', { name: 'แก้ไข' }).first()).toBeVisible();
    // The money belongs to the owner
    expect((await helper.request.get('/api/v1/seller/wallet')).status()).toBe(403);
    expect((await helper.request.get('/api/v1/seller/orders')).status()).toBe(403);
  });

  await test.step('leave', async () => {
    await seller.reload();
    await seller.getByRole('button', { name: `นำออก ${username}` }).click();
    await expect(async () => {
      expect((await helper.request.get('/api/v1/seller/shop')).ok()).toBe(false);
    }).toPass({ timeout: 20_000 });
  });
});

/** A shop for each browser: its page is saved as a whole. */
const DECORATED: Record<string, string> = {
  'chromium-desktop': 'seller4',
  'mobile-safari': 'seller5',
  'firefox-desktop': 'seller6',
};

test('a draft is finished in a table and shown on the page of the shop', async ({
  browser,
}, testInfo) => {
  // It waits up to a minute and a quarter for the planned time
  test.setTimeout(150_000);
  const name = `Draft ${testInfo.project.name} ${Date.now()}`;
  const seller = await signIn(browser, DECORATED[testInfo.project.name]);
  const { id } = await (await seller.request.get('/api/v1/seller/shop')).json();
  const visitor = await (await browser.newContext()).newPage();
  seller.on('dialog', (dialog) => dialog.accept());

  await test.step('nobody sees a draft', async () => {
    await seller.goto('/seller/products/new');
    await seller.getByLabel('ชื่อสินค้า').fill(name);
    await seller.getByLabel('หมวดหมู่').selectOption({ index: 1 });
    await seller.getByPlaceholder('SKU').fill(name.replaceAll(' ', '-'));
    await seller.getByPlaceholder('ราคา (บาท)').fill('200');
    await seller.getByRole('radio', { name: /ยังไม่ขาย/ }).check();
    await seller.getByRole('button', { name: 'บันทึกสินค้า' }).click();
    await expect(seller).toHaveURL('/seller');
    const row = seller
      .getByRole('listitem')
      .filter({ hasText: name, has: seller.getByRole('link', { name: 'สต็อก' }) });
    await expect(row).toContainText('ร่าง ยังไม่เปิดขาย');
    await visitor.goto(`/shops/${id}?q=${encodeURIComponent(name)}`);
    await expect(visitor.getByRole('link', { name })).toHaveCount(0);
  });

  await test.step('price and stock are changed in the table', async () => {
    const stock = seller.getByLabel(`คงคลัง ${name}`);
    // Inventory hears about new products through Kafka
    await expect(async () => {
      await seller.goto('/seller/products/table');
      await seller.getByLabel('ค้นหาสินค้าของร้าน').fill(name);
      await seller.getByRole('button', { name: 'ค้นหา' }).click();
      await expect(stock).toBeVisible({ timeout: 2_000 });
    }).toPass({ timeout: 20_000 });
    await seller.getByLabel(`ราคา ${name}`).fill('180');
    await stock.fill('7');
    await stock.blur();
    await seller.getByRole('button', { name: /บันทึก \(\d\)/ }).click();
    await expect(seller.getByRole('status').filter({ hasText: 'บันทึก' })).toBeVisible();
    await seller.reload();
    await seller.getByLabel('ค้นหาสินค้าของร้าน').fill(name);
    await seller.getByRole('button', { name: 'ค้นหา' }).click();
    await expect(stock).toHaveValue('7');
    await expect(seller.getByLabel(`ราคา ${name}`)).toHaveValue(/^180/);
  });

  await test.step('it goes on sale at the planned time', async () => {
    await seller.goto('/seller');
    const row = seller
      .getByRole('listitem')
      .filter({ hasText: name, has: seller.getByRole('link', { name: 'สต็อก' }) });
    await row.getByRole('link', { name: 'แก้ไข' }).click();
    await seller.getByLabel('รายละเอียด').fill('Created by the end-to-end test');
    await seller.getByRole('radio', { name: /ตั้งเวลาขาย/ }).check();
    await seller.getByLabel('เริ่มขายเมื่อ').fill(localTime(1));
    await seller.getByRole('button', { name: 'บันทึกสินค้า' }).click();
    await expect(seller).toHaveURL('/seller');
    await expect(row).toContainText('เริ่มขาย');
    // Not later than a minute from now, and the shop looks every 15 seconds
    await expect(async () => {
      await visitor.goto(`/shops/${id}?q=${encodeURIComponent(name)}`);
      await expect(visitor.getByRole('link', { name }).first()).toBeVisible({ timeout: 2_000 });
    }).toPass({ timeout: 90_000 });
  });

  await test.step('the shop recommends it and puts it into a group', async () => {
    await seller.goto('/seller/front');
    await seller.getByLabel(/เลือกรูปปก|เปลี่ยนรูปปก/).setInputFiles(join(PICTURES, 'desk-lamp.webp'));
    await expect(seller.getByText('บันทึกรูปปกแล้ว')).toBeVisible();
    const featured = seller.getByRole('region', { name: 'สินค้าแนะนำ' });
    const groups = seller.getByRole('region', { name: 'กลุ่มสินค้าของร้าน' });
    const old = seller.getByRole('button', { name: /^(เอาออก: |ลบกลุ่ม )/ });
    // One after the other: the page draws itself again after each
    for (let left = await old.count(); left > 0; left--) {
      await old.first().click();
      await expect(old).toHaveCount(left - 1);
    }
    await featured.getByLabel('ค้นหาสินค้าของร้านแล้วกดเลือก').fill(name);
    await featured.getByLabel('ค้นหาสินค้าของร้านแล้วกดเลือก').press('Enter');
    await featured.getByRole('button', { name: `เลือก ${name}` }).click();
    await groups.getByRole('button', { name: '+ เพิ่มกลุ่ม' }).click();
    await groups.getByLabel('ชื่อกลุ่ม').fill('For the test');
    await groups.getByLabel('ค้นหาสินค้าของร้านแล้วกดเลือก').fill(name);
    await groups.getByLabel('ค้นหาสินค้าของร้านแล้วกดเลือก').press('Enter');
    await groups.getByRole('button', { name: `เลือก ${name}` }).click();
    await seller.getByRole('button', { name: 'บันทึกหน้าร้าน' }).click();
    await expect(seller.getByText('บันทึกหน้าร้านแล้ว')).toBeVisible();

    await visitor.goto(`/shops/${id}`);
    await expect(visitor.getByTestId('shop-cover')).toHaveJSProperty('complete', true);
    await expect(visitor.getByTestId('featured').getByRole('link', { name })).toBeVisible();
    await visitor.getByRole('button', { name: 'For the test (1)' }).click();
    await expect(visitor).toHaveURL(/group=/);
    await expect(visitor.getByTestId('featured')).toHaveCount(0);
    await expect(visitor.getByRole('link', { name }).first()).toBeVisible();
  });
});
