/** People and companies in Thailand have the same kind of number, whose last digit checks the others. */
export function isTaxId(text: string): boolean {
  if (!/^[0-9]{13}$/.test(text)) {
    return false;
  }
  const digits = [...text].map(Number);
  const sum = digits.slice(0, 12).reduce((total, digit, index) => total + digit * (13 - index), 0);
  return digits[12] === (11 - (sum % 11)) % 10;
}
