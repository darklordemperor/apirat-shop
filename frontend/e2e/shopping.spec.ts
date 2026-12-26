import { expect, Locator, Page } from '@playwright/test';
import { join } from 'node:path';
import { signIn } from './sign-in';
import { test } from './test';

// Needs the whole system with the demo data of scripts/seed-demo.mjs. Every run adds its own product, so browsers
// can run at the same time and tests can be repeated.

const PICTURE = join(__dirname, '../public/product-images/ceramic-mug.webp');

async function addProduct(seller: Page, name: string): Promise<void> {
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
}

async function putInStock(seller: Page, name: string): Promise<void> {
  const row = seller.getByRole('listitem').filter({ hasText: name });
  // The panels above the products push them down as they arrive
  await seller.waitForLoadState('networkidle');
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
  await seller.getByRole('button', { name: 'บันทึก', exact: true }).click();
  await expect(seller.getByText('พร้อมขาย 3')).toBeVisible();
}

/** Pays with the wallet, or with cash when the parcel arrives. */
async function buy(
  customer: Page,
  name: string,
  quantity = 1,
  { size, gift, cash }: { size?: string; gift?: string; cash?: boolean } = {},
): Promise<void> {
  await customer.goto('/wallet');
  await customer.getByLabel('จำนวนเงิน (บาท)').fill('500');
  await customer.getByRole('button', { name: 'เติมเงิน' }).click();
  await expect(customer.getByText('เติมเงิน ฿500.00 เรียบร้อย')).toBeVisible();

  await customer.goto(`/?q=${encodeURIComponent(name)}`);
  await customer.getByTestId('product-grid').getByRole('link', { name }).first().click();
  const picture = customer.getByRole('img', { name });
  if (size) {
    await customer.getByRole('button', { name: size, exact: true }).click();
  } else {
    await expect(picture).toHaveJSProperty('naturalWidth', 800);
  }
  await customer.getByLabel('จำนวน').fill(String(quantity));
  await customer.getByRole('button', { name: 'เพิ่มลงตะกร้า' }).click();
  await customer.getByRole('link', { name: 'ดูตะกร้า' }).click();

  const item = customer.getByTestId('cart-item').filter({ hasText: name });
  await expect(item).toBeVisible();
  await item.getByRole('button', { name: 'เก็บไว้ซื้อทีหลัง' }).click();
  const saved = customer.getByTestId('saved-item').filter({ hasText: name });
  await expect(saved).toContainText(`จำนวน ${quantity}`);
  await expect(item).toHaveCount(0);
  await saved.getByRole('button', { name: 'ย้ายกลับไปตะกร้า' }).click();
  await expect(item.getByRole('spinbutton')).toHaveValue(String(quantity));
  await expect(saved).toHaveCount(0);
  // The demo customer has other things in the cart
  for (const other of await customer.getByTestId('cart-item').filter({ hasNotText: name }).all()) {
    await other.getByRole('checkbox').uncheck();
  }
  const savedAddresses = customer.waitForResponse('**/api/v1/users/me/addresses');
  await customer.getByRole('button', { name: 'ยืนยันคำสั่งซื้อ' }).click();
  await expect(customer.getByTestId('confirm-item')).toHaveCount(1);
  await expect(customer.getByTestId('confirm-item')).toContainText(name);
  if ((await (await savedAddresses).json()).length > 0) {
    await customer.getByRole('radio', { name: 'ส่งไปที่อยู่อื่น' }).check();
  }
  await customer.getByLabel('บันทึกที่อยู่นี้ไว้ใช้ครั้งต่อไป').uncheck();
  await customer.getByLabel('ชื่อผู้รับ').fill('E2E Customer');
  await customer.getByLabel('เบอร์โทรศัพท์').fill('0812345678');
  await customer.getByRole('textbox', { name: 'ที่อยู่' }).fill(`Address of ${name}`);
  await customer.getByLabel('รหัสไปรษณีย์').fill('10110');
  if (gift) {
    await customer.getByRole('checkbox', { name: 'ส่งเป็นของขวัญ' }).check();
    await customer.getByLabel('ข้อความถึงผู้รับ').fill(gift);
  }
  await customer.getByRole('radio', { name: cash ? 'เก็บเงินปลายทาง' : 'กระเป๋าเงิน' }).check();
  await customer.getByRole('button', { name: 'ยืนยันสั่งซื้อ' }).click();
  if (cash) {
    await expect(customer.getByText(/เตรียมเงิน ฿/)).toBeVisible({ timeout: 20_000 });
    return;
  }
  // It is paid from the wallet by itself, as chosen
  await expect(customer.getByRole('heading', { name: /ชำระเงินเรียบร้อย/ })).toBeVisible({
    timeout: 20_000,
  });
}

/** Returns the number of the order. */
async function ship(seller: Page, name: string): Promise<string> {
  await seller.goto('/seller/orders');
  const order = orderOf(seller, name);
  await expect(order).toContainText(`Address of ${name}`);
  const number = (await order.innerText()).match(/เลขที่\s+([0-9A-F]{8})/)![1];
  // The customer has chosen the carrier
  await expect(order.getByLabel('บริษัทขนส่ง')).toBeDisabled();
  await order.getByLabel('เลขพัสดุ').fill('TH0123456789A');
  await order.getByRole('button', { name: 'ยืนยันว่าจัดส่งแล้ว' }).click();
  await expect(order).toHaveCount(0);
  return number;
}

/** As {@link ship}, on the page for many orders. */
async function shipWithOthers(seller: Page, name: string): Promise<void> {
  await seller.goto('/seller/orders');
  await seller.getByRole('link', { name: 'จัดส่งหลายรายการ' }).click();
  const parcel = seller.getByTestId('parcel').filter({ hasText: name });
  await expect(parcel).toBeVisible();
  // The other orders belong to other tests
  await seller.getByLabel('เลือกทั้งหมด').check();
  await seller.getByLabel('เลือกทั้งหมด').uncheck();
  await expect(parcel.getByRole('checkbox')).not.toBeChecked();
  await parcel.getByRole('checkbox').check();
  await parcel.getByLabel('เลขพัสดุ').fill('TH0123456789B');
  await seller.getByRole('button', { name: 'จัดส่งที่เลือก (1)' }).click();
  await expect(seller.getByText('จัดส่งแล้ว 1 รายการ')).toBeVisible();
  await expect(parcel).toHaveCount(0);
}

function orderOf(page: Page, name: string): Locator {
  return page.getByTestId('order').filter({ hasText: name });
}

test('a product goes from the seller to the customer', async ({ browser }, testInfo) => {
  test.slow();
  const name = `E2E ${testInfo.project.name} ${Date.now()}`;

  const seller = await signIn(browser, 'seller1');
  await test.step('seller adds a product with a picture', () => addProduct(seller, name));
  await test.step('seller puts it in stock', () => putInStock(seller, name));

  const customer = await signIn(browser, 'customer1');
  await test.step('customer finds it and pays', () => buy(customer, name));
  const number = await test.step('seller ships it', () => ship(seller, name));

  await test.step('customer finds it by its number and receives it', async () => {
    await customer.goto('/orders');
    await customer
      .getByRole('navigation', { name: 'สถานะคำสั่งซื้อ' })
      .getByRole('button', { name: 'ยกเลิก' })
      .click();
    await expect(orderOf(customer, name)).toHaveCount(0);
    await customer.getByRole('searchbox', { name: 'เลขที่คำสั่งซื้อ' }).fill(`#${number}`);
    await customer.getByRole('button', { name: 'ค้นหา' }).click();
    await expect(customer.getByTestId('order')).toHaveCount(1);
    await expect(orderOf(customer, name).getByRole('img', { name })).toBeVisible();
    await expect(orderOf(customer, name)).toContainText(/· เลขพัสดุ\s+TH0123456789A/);
    await orderOf(customer, name).getByRole('button', { name: 'ได้รับสินค้าแล้ว' }).click();
  });

  await test.step('customer is asked for a review at once', async () => {
    await customer.waitForURL('**/orders/*/review');
    const text = customer.getByLabel('ข้อความรีวิว');
    // The catalog hears about the purchase through Kafka, and the page waits for it
    await expect(text).toBeVisible({ timeout: 20_000 });
    const fourStars = customer.getByRole('radio', { name: '4 ดาว' });
    await customer.locator('label').filter({ has: fourStars }).click();
    await expect(fourStars).toBeChecked();
    await text.fill('Reviewed by the end-to-end test');
    await customer.getByRole('button', { name: 'ส่งรีวิว' }).click();
    await expect(customer.getByText('บันทึกรีวิวแล้ว ขอบคุณ')).toBeVisible();
    await expect(customer.getByRole('button', { name: 'ลบรีวิว' })).toBeVisible();
    await customer.getByRole('link', { name: 'คำสั่งซื้อของฉัน' }).first().click();
    await expect(orderOf(customer, name)).toContainText('สำเร็จ');
  });

  await test.step('customer gets points and a tax invoice for it', async () => {
    await orderOf(customer, name).getByRole('link', { name: 'ใบกำกับภาษี' }).click();
    const taxId = customer.getByLabel('เลขประจำตัวผู้เสียภาษี');
    await taxId.fill('1101700230705');
    await customer.getByRole('button', { name: 'ออกใบกำกับภาษี' }).click();
    await expect(customer.getByText('เลข 13 หลักไม่ถูกต้อง')).toBeVisible();
    await taxId.fill('1101700230708');
    await customer.getByRole('button', { name: 'ออกใบกำกับภาษี' }).click();
    await expect(customer.getByTestId('invoice-number')).toHaveText(/^20\d\d-\d{6}$/);
    const invoice = await customer.getByTestId('invoice-number').innerText();
    await seller.goto('/seller/tax-invoices');
    await expect(seller.getByTestId('invoice').filter({ hasText: invoice })).toBeVisible();
    await customer.goto('/points');
    await expect(
      customer.getByTestId('points-entry').filter({ hasText: `คำสั่งซื้อ ${number}` }),
    ).toContainText('+1');
  });

  await test.step('seller is paid', async () => {
    const sale = seller.getByTestId('wallet-entry').filter({ hasText: `#${number}` });
    // The payment service hears about it through Kafka
    await expect(async () => {
      await seller.goto('/seller/earnings');
      await expect(sale).toContainText('หักค่าธรรมเนียมแล้ว ฿6.28', { timeout: 2_000 });
    }).toPass({ timeout: 20_000 });
  });

  await test.step('customer hears that it was shipped, and seller that it was sold', async () => {
    await customer.goto('/notifications');
    await expect(
      customer.getByRole('listitem').filter({ hasText: name }).filter({ hasText: 'ร้านส่งสินค้าแล้ว' }),
    ).toBeVisible();
    await seller.goto('/notifications');
    await expect(
      seller.getByRole('listitem').filter({ hasText: name }).filter({ hasText: 'มีคำสั่งซื้อใหม่' }),
    ).toBeVisible();
  });

  await test.step('everybody sees the review, and customer puts it on the wishlist', async () => {
    await customer.goto('/orders');
    await orderOf(customer, name).getByRole('link', { name: 'รีวิวสินค้า' }).click();
    await customer.getByRole('link', { name: 'ดูหน้าสินค้า' }).click();
    await customer.waitForURL('**/products/**');
    await expect(customer.getByTestId('review')).toContainText('c***1');
    await expect(customer.getByRole('img', { name: '4.0 จาก 5 ดาว 1 รีวิว' })).toBeVisible();
    const saved = customer.waitForResponse('**/api/v1/wishlist/*');
    await customer.getByRole('button', { name: `รายการโปรด: ${name}` }).click();
    expect((await saved).ok()).toBe(true);
    await customer.goto('/wishlist');
    await expect(customer.getByRole('link', { name }).first()).toBeVisible();
  });

  await test.step('another customer finds the review helpful', async () => {
    const reader = await signIn(browser, 'customer2');
    await reader.goto(`/?q=${encodeURIComponent(name)}`);
    await reader.getByTestId('product-grid').getByRole('link', { name }).first().click();
    const helpful = reader.getByTestId('review').getByRole('button', { name: 'มีประโยชน์' });
    await helpful.click();
    await expect(helpful).toContainText('(1)');
    await expect(helpful).toHaveAttribute('aria-pressed', 'true');
  });

  await test.step('seller answers the review', async () => {
    await seller.goto('/seller/reviews');
    await seller.getByLabel('รีวิวที่จะแสดง').selectOption('ยังไม่ได้ตอบ');
    const review = seller.getByTestId('shop-review').filter({ hasText: name });
    await review.getByRole('textbox').fill('Answered by the end-to-end test');
    await review.getByRole('button', { name: 'ตอบรีวิว' }).click();
    await expect(review).toHaveCount(0);
    await customer.getByRole('link', { name }).first().click();
    await expect(customer.getByTestId('review')).toContainText('Answered by the end-to-end test');
  });

  await test.step('customer asks about it, and everybody reads the answer', async () => {
    await customer.getByLabel('คำถามของคุณ').fill('Is it real?');
    await customer.getByRole('button', { name: 'ส่งคำถาม' }).click();
    await expect(customer.getByTestId('waiting-question')).toContainText('Is it real?');
    await seller.goto('/seller/questions');
    const question = seller.getByTestId('shop-question').filter({ hasText: name });
    await question.getByRole('textbox').fill('As real as a test can be');
    await question.getByRole('button', { name: 'ตอบคำถาม' }).click();
    await expect(question.getByRole('button', { name: 'แก้คำตอบ' })).toBeVisible();
    const visitor = await (await browser.newContext()).newPage();
    await visitor.goto(customer.url());
    await expect(visitor.getByTestId('question')).toContainText('As real as a test can be');
  });

  await test.step('customer reports the product, and an admin finds nothing wrong', async () => {
    await customer.getByRole('button', { name: 'รายงานสินค้านี้' }).click();
    const form = customer.getByTestId('report-form');
    await form.getByLabel('มีปัญหาอะไร').selectOption('ข้อมูลไม่ตรงความจริง');
    await form.getByRole('button', { name: 'ส่งรายงาน' }).click();
    await expect(customer.getByText('ขอบคุณที่แจ้ง')).toBeVisible();
    const admin = await signIn(browser, 'admin1');
    await admin.goto('/admin/content-reports');
    const report = admin.getByTestId('content-report').filter({ hasText: name });
    await expect(report).toContainText('ข้อมูลไม่ตรงความจริง');
    await report.getByRole('button', { name: 'ไม่มีปัญหา' }).click();
    await report.getByLabel('เหตุผล').fill('It is only a test');
    await report.getByRole('button', { name: 'ยกคำรายงาน' }).click();
    await expect(report).toHaveCount(0);
  });
});

test('cash on delivery is paid for the parcel that the customer takes', async ({
  browser,
}, testInfo) => {
  test.slow();
  const name = `E2E cash ${testInfo.project.name} ${Date.now()}`;
  const seller = await signIn(browser, 'seller1');
  await addProduct(seller, name);
  await putInStock(seller, name);
  const customer = await signIn(browser, 'customer5');

  await test.step('the customer takes it', async () => {
    await buy(customer, name, 1, { cash: true });
    await ship(seller, name);
    await customer.goto('/orders');
    const order = orderOf(customer, name);
    await expect(order.getByTestId('cash')).toContainText('เก็บเงินปลายทาง ฿');
    await expect(order.getByRole('link', { name: 'ใบเสร็จ' })).toHaveCount(0);
    await order.getByRole('button', { name: 'ได้รับสินค้าแล้ว' }).click();
    await customer.waitForURL('**/orders/*/review');
    await customer.goto('/orders');
    await expect(order.getByTestId('cash')).toHaveText('จ่ายปลายทางแล้ว');
    await order.getByRole('link', { name: 'ใบเสร็จ' }).click();
    await expect(customer.getByText('เงินสดปลายทาง')).toBeVisible();
  });

  await test.step('the customer cancels one before it is sent, so nobody pays', async () => {
    await buy(customer, name, 1, { cash: true });
    await customer.goto('/orders');
    const order = orderOf(customer, name).first();
    await expect(order.getByTestId('order-status')).toHaveText('ยืนยันแล้ว');
    customer.once('dialog', (dialog) => void dialog.accept());
    await order.getByRole('button', { name: 'ยกเลิกคำสั่งซื้อ' }).click();
    await expect(order.getByTestId('order-status')).toHaveText('ยกเลิกแล้ว');
    await expect(order.getByTestId('refund-status')).toHaveCount(0);
  });
});

test('an admin decides about a return that the seller refuses', async ({ browser }, testInfo) => {
  test.slow();
  const name = `E2E return ${testInfo.project.name} ${Date.now()}`;
  const seller = await signIn(browser, 'seller1');
  await addProduct(seller, name);
  await putInStock(seller, name);
  const customer = await signIn(browser, 'customer1');
  await buy(customer, name);
  await shipWithOthers(seller, name);

  await customer.goto('/orders');
  await orderOf(customer, name).getByRole('button', { name: 'ขอคืนสินค้า' }).click();
  await orderOf(customer, name).getByLabel('เหตุผลที่ขอคืน').fill('It is broken');
  await orderOf(customer, name).getByRole('button', { name: 'ส่งคำขอคืนสินค้า' }).click();
  await expect(orderOf(customer, name).getByTestId('order-status')).toHaveText('ขอคืนสินค้า');

  await seller.goto('/seller/orders');
  await seller.getByLabel('สถานะคำสั่งซื้อ').selectOption('ลูกค้าขอคืนสินค้า');
  await expect(orderOf(seller, name)).toContainText('It is broken');
  await orderOf(seller, name).getByRole('button', { name: 'ไม่รับคืน' }).click();
  await orderOf(seller, name).getByLabel('เหตุผล').fill('It was fine');
  await orderOf(seller, name).getByRole('button', { name: 'ไม่รับคืน' }).click();
  await expect(orderOf(seller, name)).toHaveCount(0);

  const admin = await signIn(browser, 'admin1');
  await admin.goto('/admin/returns');
  await expect(orderOf(admin, name)).toContainText('It was fine');
  await orderOf(admin, name).getByRole('button', { name: 'ให้คืนเงินลูกค้า' }).click();
  await orderOf(admin, name).getByLabel('เหตุผล').fill('The photo shows it');
  await orderOf(admin, name).getByRole('button', { name: 'คืนเงินลูกค้า' }).click();
  await expect(orderOf(admin, name)).toHaveCount(0);

  await expect(async () => {
    await customer.goto('/orders');
    await expect(orderOf(customer, name).getByTestId('refund-status')).toHaveText('คืนเงินแล้ว', {
      timeout: 2_000,
    });
  }).toPass({ timeout: 20_000 });
  await expect(orderOf(customer, name)).toContainText('The photo shows it');
});

test('a part of an order goes back and is sold again', async ({ browser }, testInfo) => {
  test.slow();
  const name = `E2E part ${testInfo.project.name} ${Date.now()}`;
  const seller = await signIn(browser, 'seller1');
  await addProduct(seller, name);
  await putInStock(seller, name);
  const stockPage = seller.url();
  const customer = await signIn(browser, 'customer1');
  await buy(customer, name, 2);
  await ship(seller, name);

  await customer.goto('/orders');
  const order = orderOf(customer, name);
  await order.getByRole('button', { name: 'ขอคืนสินค้า' }).click();
  await order.getByLabel(new RegExp(`จาก 2 ชิ้น · ${name}`)).fill('1');
  await order.getByLabel('เหตุผลที่ขอคืน').fill('One is too many');
  await order.getByRole('button', { name: 'ส่งคำขอคืนสินค้า' }).click();
  await expect(order.getByTestId('order-status')).toHaveText('ขอคืนสินค้า');

  await seller.goto('/seller/orders');
  await seller.getByLabel('สถานะคำสั่งซื้อ').selectOption('ลูกค้าขอคืนสินค้า');
  await orderOf(seller, name)
    .getByRole('button', { name: /รับคืนและคืนเงิน\s+฿125\.50/ })
    .click();
  // The list shows every order now, so this one stays
  await expect(orderOf(seller, name).getByTestId('order-status')).toHaveText('สำเร็จ');
  await orderOf(seller, name).getByRole('button', { name: 'ใส่สินค้าที่คืนกลับเข้าสต็อก' }).click();
  await orderOf(seller, name).getByRole('button', { name: 'ใส่กลับเข้าสต็อก' }).click();
  await expect(orderOf(seller, name).getByTestId('restocked')).toContainText('1 ชิ้น');
  await expect(async () => {
    await seller.goto(stockPage);
    await expect(seller.getByText('พร้อมขาย 2')).toBeVisible({ timeout: 2_000 });
  }).toPass({ timeout: 20_000 });

  await expect(async () => {
    await customer.goto('/orders');
    await expect(order.getByTestId('refund-status')).toContainText('คืนเงินแล้ว', { timeout: 2_000 });
  }).toPass({ timeout: 20_000 });
  await expect(order.getByTestId('order-status')).toHaveText('สำเร็จ');
});

test('a gift does not fit and is exchanged for another size', async ({ browser }, testInfo) => {
  test.slow();
  const name = `E2E gift ${testInfo.project.name} ${Date.now()}`;
  const seller = await signIn(browser, 'seller1');
  const customer = await signIn(browser, 'customer1');
  const statusOf = (page: Page) => orderOf(page, name).getByTestId('order-status');

  await test.step('seller adds a product in two sizes', async () => {
    const categories = await (await seller.request.get('/api/v1/categories')).json();
    await seller.goto('/seller/products/csv');
    await seller.getByLabel('ไฟล์ CSV').setInputFiles({
      name: 'products.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(
        'name,description,category,option1_name,option1_value,sku,price,opening_stock\r\n' +
          `${name},Soft,${categories[0].name},Size,M,${name}-M,100,4\r\n` +
          `${name},,,Size,L,${name}-L,100,4\r\n`,
      ),
    });
    await seller.getByRole('button', { name: 'อัปโหลด' }).click();
    await expect(seller.getByTestId('import-result')).toContainText('เพิ่มใหม่ 1');
  });

  await test.step('customer sends it to a friend', () =>
    buy(customer, name, 1, { size: 'M', gift: 'Happy birthday' }));

  await test.step('the slip in the parcel has the message, but no price', async () => {
    await seller.goto('/seller/orders/ship');
    await seller.evaluate(() => (window.print = () => undefined));
    await seller.getByRole('button', { name: /พิมพ์ใบแนบพัสดุ/ }).click();
    const slip = seller.getByTestId('slip').filter({ hasText: name });
    await expect(slip).toContainText('Happy birthday');
    await expect(slip).not.toContainText('฿');
    await ship(seller, name);
  });

  await test.step('customer asks for the other size', async () => {
    await customer.goto('/orders');
    const order = orderOf(customer, name);
    await order.getByRole('button', { name: 'ขอเปลี่ยนไซซ์หรือแบบ' }).click();
    await order.getByLabel('เปลี่ยนเป็น').selectOption('L');
    await order.getByLabel('เหตุผลที่ขอเปลี่ยน').fill('Too tight');
    await order.getByRole('button', { name: 'ส่งคำขอเปลี่ยน' }).click();
    await expect(statusOf(customer)).toHaveText('ขอเปลี่ยนสินค้า');
  });

  await test.step('seller accepts once the new one is reserved', async () => {
    const accept = orderOf(seller, name).getByRole('button', { name: 'รับเปลี่ยนสินค้า', exact: true });
    // The inventory answers through Kafka
    await expect(async () => {
      await seller.goto('/seller/orders');
      await seller.getByLabel('สถานะคำสั่งซื้อ').selectOption('ลูกค้าขอเปลี่ยนสินค้า');
      await expect(orderOf(seller, name)).toContainText('Too tight');
      await expect(accept).toBeEnabled({ timeout: 1_000 });
    }).toPass({ timeout: 20_000 });
    await accept.click();
    await expect(statusOf(seller)).toHaveText('กำลังเปลี่ยนสินค้า');
  });

  await test.step('customer sends it back, and seller sends the new one', async () => {
    await customer.goto('/orders');
    await orderOf(customer, name).getByLabel('เลขพัสดุ').fill('TH0123456789C');
    await orderOf(customer, name).getByRole('button', { name: 'แจ้งเลขพัสดุ' }).click();
    await expect(orderOf(customer, name)).toContainText('TH0123456789C');
    await seller.goto('/seller/orders');
    await seller.getByLabel('สถานะคำสั่งซื้อ').selectOption('กำลังเปลี่ยนสินค้า');
    await expect(orderOf(seller, name)).toContainText('TH0123456789C');
    await orderOf(seller, name).getByLabel('เลขพัสดุ').fill('TH0123456789D');
    await orderOf(seller, name).getByRole('button', { name: 'ยืนยันว่าจัดส่งแล้ว' }).click();
    await expect(orderOf(seller, name)).toHaveCount(0);
  });

  await test.step('customer keeps the new one, and the old one is back in stock', async () => {
    await customer.goto('/orders');
    await expect(orderOf(customer, name)).toContainText('TH0123456789D');
    await orderOf(customer, name).getByRole('button', { name: 'ได้รับสินค้าแล้ว' }).click();
    await customer.waitForURL('**/orders/*/review');
    await expect(async () => {
      await seller.goto('/seller/products/table');
      await seller.getByLabel('ค้นหาสินค้าของร้าน').fill(name);
      await seller.getByRole('button', { name: 'ค้นหา' }).click();
      await expect(seller.getByLabel(`คงคลัง ${name} M`)).toHaveValue('4', { timeout: 2_000 });
      await expect(seller.getByLabel(`คงคลัง ${name} L`)).toHaveValue('3');
    }).toPass({ timeout: 20_000 });
  });
});

test('admin sees what goes on in the whole shop', async ({ browser }) => {
  const admin = await signIn(browser, 'admin1');
  await admin.goto('/admin');
  await expect(admin).toHaveURL('/admin/overview');
  await expect(admin.getByTestId('waiting')).toHaveCount(7);
  await expect(admin.getByText('กำลังโหลด')).toHaveCount(0);
  await expect(admin.getByText('โหลดไม่ได้')).toHaveCount(0);
  await expect(admin.getByRole('alert')).toHaveCount(0);
  // The login of this test is new enough to change something
  await expect(admin.getByTestId('login-too-old')).toHaveCount(0);
});

test('admin says which words mean the same', async ({ browser, browserName }) => {
  test.skip(browserName !== 'chromium', 'A word can be in one group only');
  const word = `e2e${Date.now()}`;
  const admin = await signIn(browser, 'admin1');
  await admin.goto('/admin/search');
  await admin.getByLabel('คำที่แปลว่าสิ่งเดียวกัน').fill(`${word}, กระเป๋าผ้าแคนวาส`);
  await admin.getByRole('button', { name: 'บันทึกคำพ้อง' }).click();
  const group = admin.getByTestId('synonyms').filter({ hasText: word });
  await expect(group).toHaveCount(1);
  await admin.goto(`/?q=${word}`);
  const product = admin.getByRole('link', { name: 'กระเป๋าผ้าแคนวาส' });
  await expect(product.first()).toBeVisible();
  await admin.goto('/admin/search');
  await group.getByRole('button', { name: /^ลบ/ }).click();
  await expect(group).toHaveCount(0);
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
