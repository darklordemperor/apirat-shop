/** The number as typed or copied by a person, without the "#" and spaces around it. */
export function orderNumber(text: string): string {
  return text.replace(/[#\s]/g, '');
}
