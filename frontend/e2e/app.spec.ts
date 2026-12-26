import { expect } from '@playwright/test';
import { test } from './test';

// Only Chromium can be told that a message has arrived. The dev server has no service worker.
test.skip(({ browserName }) => browserName !== 'chromium', 'Needs the protocol of Chromium');
test.skip(!process.env['E2E_BASE_URL'], 'Needs a production build');

// The small Chromium that tests use otherwise shows no notifications
test.use({ channel: 'chromium' });

test('website works as an app: installable, offline, and with messages', async ({
  browser,
  baseURL,
}) => {
  const context = await browser.newContext({ permissions: ['notifications'] });
  const page = await context.newPage();
  await page.goto('/');

  await test.step('it can be installed in both languages', async () => {
    const devtools = await context.newCDPSession(page);
    const { errors, data } = await devtools.send('Page.getAppManifest');
    expect(errors).toEqual([]);
    const manifest = JSON.parse(data!);
    expect(manifest).toMatchObject({ lang: 'th', start_url: '/' });
    for (const { src } of manifest.icons) {
      expect((await page.request.get(src)).headers()['content-type']).toBe('image/png');
    }
    const english = await page.request.get('/en/manifest.webmanifest');
    expect(await english.json()).toMatchObject({ id: manifest.id, lang: 'en', start_url: '/en/' });
  });

  await test.step('a message appears', async () => {
    await page.evaluate(() => navigator.serviceWorker.ready);
    const devtools = await context.newCDPSession(page);
    const registered = new Promise<string>((resolve) =>
      devtools.on('ServiceWorker.workerRegistrationUpdated', ({ registrations }) =>
        resolve(registrations[0].registrationId),
      ),
    );
    await devtools.send('ServiceWorker.enable');
    await devtools.send('ServiceWorker.deliverPushMessage', {
      origin: baseURL!,
      registrationId: await registered,
      data: JSON.stringify({
        title: 'ร้านส่งสินค้าแล้ว',
        body: 'Mug · Shop',
        url: '/products/ceramic-mug',
        tag: '1',
        lang: 'th',
      }),
    });
    const shown = () =>
      page.evaluate(async () => {
        const registration = await navigator.serviceWorker.ready;
        return (await registration.getNotifications()).map(({ title, body }) => [title, body]);
      });
    await expect.poll(shown).toEqual([['ร้านส่งสินค้าแล้ว', 'Mug · Shop']]);
  });

  await test.step('without internet it says so, and comes back', async () => {
    await context.setOffline(true);
    await page.goto('/cart');
    await expect(page.getByRole('heading', { name: 'ไม่มีอินเทอร์เน็ต' })).toBeVisible();
    await context.setOffline(false);
    await page.getByRole('link', { name: 'ลองอีกครั้ง' }).click();
    await expect(page.getByTestId('top-header')).toBeVisible();
  });
});
