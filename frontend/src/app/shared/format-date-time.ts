import { LOCALE } from '../core/language';

/** For the value of an input of the type "datetime-local", which has no time zone. */
export function toDateTimeInput(value: string): string {
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

export function formatDateTime(value: string): string {
  return new Date(value).toLocaleString(LOCALE, { dateStyle: 'medium', timeStyle: 'short' });
}
