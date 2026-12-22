/** First consonant or letter of a name; Thai leading vowels (เ แ โ ใ ไ) look broken on their own. */
export function productInitial(name: string): string {
  return name.replace(/^[เแโใไ]/, '').charAt(0) || name.charAt(0);
}
