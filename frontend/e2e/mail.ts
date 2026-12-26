import { APIRequestContext, expect } from '@playwright/test';

// Emails of the development system end up in Mailpit instead of a real mailbox.
const MAILPIT = process.env['MAILPIT_URL'] ?? 'http://localhost:8025';

/** The text of the newest email that matches; emails arrive a moment after the page says so. */
export async function newestMail(
  request: APIRequestContext,
  email: string,
  words: string,
): Promise<string> {
  let text = '';
  await expect(async () => {
    const query = encodeURIComponent(`to:"${email}" ${words}`);
    const found = await (await request.get(`${MAILPIT}/api/v1/search?query=${query}`)).json();
    const mail = await (
      await request.get(`${MAILPIT}/api/v1/message/${found.messages[0].ID}`)
    ).json();
    text = mail.Text;
  }).toPass({ timeout: 20_000 });
  return text;
}
