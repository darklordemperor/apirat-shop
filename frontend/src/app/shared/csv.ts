/** Tells Excel that the file is UTF-8; without it Thai text is garbled. */
const BYTE_ORDER_MARK = '\uFEFF';

/** A file for spreadsheets, as in RFC 4180. */
export function toCsv(rows: readonly (readonly (string | number | null)[])[]): string {
  return BYTE_ORDER_MARK + rows.map((row) => row.map(toCell).join(',') + '\r\n').join('');
}

function toCell(value: string | number | null): string {
  if (typeof value !== 'string') {
    return value === null ? '' : String(value);
  }
  // A spreadsheet would run a text like "=1+1"
  const text = /^[=+\-@\t\r]/.test(value) ? `'${value}` : value;
  return /[",\r\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
}
