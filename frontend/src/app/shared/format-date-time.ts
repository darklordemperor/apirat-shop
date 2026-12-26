import { LOCALE } from '../core/language';

/** For the value of an input of the type "datetime-local", which has no time zone. */
export function toDateTimeInput(value: string): string {
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

export function formatDateTime(value: string): string {
  return new Date(value).toLocaleString(LOCALE, { dateStyle: 'medium', timeStyle: 'short' });
}

/** Spreadsheets understand "2026-12-31 13:45:00" in every language. Swedish writes it like that. */
export function inThailand(time: string): string {
  return new Date(time).toLocaleString('sv-SE', { timeZone: 'Asia/Bangkok' });
}

/** For a day without a time, like "2026-12-31". It is the same day everywhere. */
export function formatDate(day: string): string {
  return new Date(day).toLocaleDateString(LOCALE, { dateStyle: 'medium', timeZone: 'UTC' });
}
