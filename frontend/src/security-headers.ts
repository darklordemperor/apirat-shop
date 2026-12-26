/** Stands in index.html where Angular looks for the nonce of its inline scripts and styles. */
export const NONCE_PLACEHOLDER = '__CSP_NONCE__';

export const SECURITY_HEADERS = {
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'DENY',
  'Referrer-Policy': 'strict-origin-when-cross-origin',
  'Permissions-Policy': 'camera=(), microphone=(), geolocation=()',
} as const;

/**
 * Only files of this site run. Keycloak is in `connect-src` because logging out is a request that the
 * gateway redirects there; without it the Keycloak session would stay open.
 */
export function contentSecurityPolicy(nonce: string, keycloakOrigin: string): string {
  return [
    `default-src 'self'`,
    `script-src 'self' 'nonce-${nonce}'`,
    `style-src 'self' 'nonce-${nonce}'`,
    // blob: is the preview of a picture or a video before the seller uploads it
    `img-src 'self' data: blob:`,
    `media-src 'self' blob:`,
    `connect-src 'self' ${keycloakOrigin}`,
    `object-src 'none'`,
    `base-uri 'self'`,
    `form-action 'self'`,
    `frame-ancestors 'none'`,
  ].join('; ');
}
