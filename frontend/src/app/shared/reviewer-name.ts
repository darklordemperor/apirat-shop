/** The name is empty after the customer deleted the account. */
export function reviewerName(name: string): string {
  return name || $localize`ลูกค้าที่ลบบัญชีแล้ว`;
}
