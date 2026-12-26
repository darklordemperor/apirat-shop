import { contentSecurityPolicy } from './security-headers';

describe('contentSecurityPolicy', () => {
  it('runs only files of this site and inline code with the nonce, and lets logging out reach Keycloak', () => {
    const policy = contentSecurityPolicy('abc', 'https://id.example.test').split('; ');

    expect(policy).toContain(`script-src 'self' 'nonce-abc'`);
    expect(policy).toContain(`connect-src 'self' https://id.example.test`);
    expect(policy).toContain(`frame-ancestors 'none'`);
    expect(policy.join()).not.toContain('unsafe');
  });
});
