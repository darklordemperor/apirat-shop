/** Every language is a build of its own, so these are fixed: "th" at / and "en" below /en/. */
export const LANGUAGE = $localize`:Code of the language@@language:th` as 'th' | 'en';
/** For dates and numbers. */
export const LOCALE = $localize`:Locale of dates and numbers@@locale:th-TH`;

const PREFIXES = { th: '', en: '/en' } as const;

export function pathIn(language: 'th' | 'en', path: string): string {
  return PREFIXES[language] + path;
}

/** The same page in another language. server.ts remembers the choice and takes `lang` out of the address again. */
export function linkTo(language: 'th' | 'en', path: string): string {
  return `${pathIn(language, path)}${path.includes('?') ? '&' : '?'}lang=${language}`;
}

/** server.ts sends people who chose English below /en/, also when they come back from the login. */
export function rememberLanguage(document: Document): void {
  document.cookie = `lang=${LANGUAGE}; path=/; max-age=31536000; samesite=lax`;
}
