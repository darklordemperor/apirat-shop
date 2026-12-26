import { test as base } from '@playwright/test';

/**
 * Closes every page of a test at its end, also those of further accounts. Each keeps a connection for live updates, and
 * WebKit allows six for all windows together: with old pages still open, the next tests would wait forever.
 */
export const test = base.extend<{ closePages: void }>({
  closePages: [
    async ({ browser }, use) => {
      await use();
      await Promise.all(browser.contexts().map((context) => context.close()));
    },
    { auto: true },
  ],
});
