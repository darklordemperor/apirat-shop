/** National form, as it is stored: mobile 10 digits, landline 9. The services check the same. */
export const THAI_PHONE = /^0(?:[689]\d{8}|[2-57]\d{7})$/;

/** The digits after +66 of whatever was typed or pasted: "081-234-5678", "+66 81 234 5678"… */
export function subscriberDigits(text: string): string {
  let digits = text.replace(/\D/g, '');
  if (/^\s*(?:\+|00)\s*66/.test(text) || (digits.startsWith('66') && digits.length >= 11)) {
    digits = digits.replace(/^0*66/, '');
  }
  digits = digits.replace(/^0+/, '');
  return digits.slice(0, /^[689]/.test(digits) ? 9 : 8);
}

/** National form to international: "0812345678" is "+66 81 234 5678". */
export function formatPhone(national: string): string {
  return `+66 ${groupDigits(subscriberDigits(national))}`;
}

/** Grouped for reading: "81 234 5678", "2 123 4567", "53 123 456". */
export function groupDigits(digits: string): string {
  const area = digits.startsWith('2') ? 1 : 2;
  return [digits.slice(0, area), digits.slice(area, area + 3), digits.slice(area + 3)]
    .filter(Boolean)
    .join(' ');
}
