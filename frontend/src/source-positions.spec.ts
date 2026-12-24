import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { SourcePositions } from './source-positions';

describe('SourcePositions', () => {
  let folder: string;

  beforeEach(() => {
    folder = mkdtempSync(join(tmpdir(), 'maps-'));
    mkdirSync(join(folder, 'browser/en'), { recursive: true });
    mkdirSync(join(folder, 'server'));
    // Column 10 of the first line comes from line 5, column 3
    const map = (source: string) =>
      JSON.stringify({ version: 3, sources: [source], names: [], mappings: 'AAAA,SAIE' });
    writeFileSync(join(folder, 'browser/main-A1.js.map'), map('src/app/cart.ts'));
    writeFileSync(join(folder, 'browser/en/main-A1.js.map'), map('src/app/cart.en.ts'));
    writeFileSync(join(folder, 'server/chunk-B2.mjs.map'), map('../../src/app/page.ts'));
  });

  afterEach(() => rmSync(folder, { recursive: true }));

  it('names the line in the code, for Chrome and for Firefox', () => {
    const positions = new SourcePositions(folder);
    expect(positions.ofBrowser('at pay (https://shop.test/main-A1.js:1:12)')).toBe(
      'at pay (src/app/cart.ts:5:3)',
    );
    expect(positions.ofBrowser('pay@http://localhost:4200/en/main-A1.js:1:10')).toBe(
      'pay@src/app/cart.en.ts:5:3',
    );
    expect(
      positions.ofServer('at new Page (file:///app/dist/frontend/server/chunk-B2.mjs:1:10)'),
    ).toBe('at new Page (src/app/page.ts:5:3)');
  });

  it('leaves alone what it does not know, and never looks outside its folder', () => {
    const positions = new SourcePositions(folder);
    for (const text of [
      'at x (https://shop.test/chunk-OLD.js:1:12)',
      'at x (https://shop.test/../../secret.js:1:12)',
      'at x (chrome-extension://abc/main-A1.js:1:12)',
      'Cannot read properties of undefined',
    ]) {
      expect(positions.ofBrowser(text)).toBe(text);
    }
  });

  it('answers soon, whatever somebody sends', () => {
    const started = performance.now();
    new SourcePositions(folder).ofBrowser('https://a/'.repeat(6_000) + 'http://'.repeat(1_000));
    expect(performance.now() - started).toBeLessThan(500);
  });
});
