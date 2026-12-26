import { TestBed } from '@angular/core/testing';
import { ThemeSwitch } from './theme';

describe('ThemeSwitch', () => {
  const root = document.documentElement;

  afterEach(() => {
    delete root.dataset['theme'];
    document.cookie = 'theme=; path=/; max-age=0';
    vi.unstubAllGlobals();
  });

  it.each([
    [false, 'dark'],
    [true, 'light'],
  ])('leaves the system (dark: %s) for %s, and follows it again', (dark, other) => {
    vi.stubGlobal('matchMedia', () => ({ matches: dark }));
    const theme = TestBed.inject(ThemeSwitch);

    theme.toggle();
    expect(root.dataset['theme']).toBe(other);
    expect(document.cookie).toContain(`theme=${other}`);

    theme.toggle();
    expect(root.dataset['theme']).toBeUndefined();
    expect(document.cookie).not.toContain('theme=');
  });
});
