/**
 * Brings src/locale/messages.en.xlf up to date with the texts in the code: `npm run i18n`.
 * Keeps every translation, drops the ones nobody uses any more, and lists what still needs a <target>.
 */
import { execFileSync } from 'node:child_process';
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const FILE = 'src/locale/messages.en.xlf';
const UNIT =
  /<trans-unit id="([^"]+)"[\s\S]*?<source>([\s\S]*?)<\/source>(?:\s*<target>([\s\S]*?)<\/target>)?/g;

const folder = mkdtempSync(join(tmpdir(), 'i18n-'));
let extracted;
try {
  const ng = join('node_modules', '@angular', 'cli', 'bin', 'ng.js');
  const options = ['--format', 'xlf', '--output-path', folder, '--out-file', 'th.xlf'];
  execFileSync(process.execPath, [ng, 'extract-i18n', ...options], {
    stdio: ['ignore', 'ignore', 'inherit'],
  });
  extracted = readFileSync(join(folder, 'th.xlf'), 'utf8');
} finally {
  rmSync(folder, { recursive: true });
}

const translations = new Map(
  existsSync(FILE)
    ? [...readFileSync(FILE, 'utf8').matchAll(UNIT)].map(([, id, , target]) => [id, target])
    : [],
);
const missing = [];
const units = [...extracted.matchAll(UNIT)].map(([, id, source]) => {
  // What an expression looks like in the code is no part of the text
  const text = source.replace(/ (equiv-text|ctype)="[^"]*"/g, '');
  const target = translations.get(id);
  if (!target) missing.push(`${id}: ${text}`);
  return [
    `      <trans-unit id="${id}" datatype="html">`,
    `        <source>${text}</source>`,
    ...(target ? [`        <target>${target}</target>`] : []),
    '      </trans-unit>',
  ].join('\n');
});

writeFileSync(
  FILE,
  `<?xml version="1.0" encoding="UTF-8" ?>
<xliff version="1.2" xmlns="urn:oasis:names:tc:xliff:document:1.2">
  <file source-language="th" target-language="en" datatype="plaintext" original="ng2.template">
    <body>
${units.join('\n')}
    </body>
  </file>
</xliff>
`,
);
console.log(`${units.length} texts, ${missing.length} without a translation`);
missing.forEach((text) => console.log(text));
process.exitCode = missing.length > 0 ? 1 : 0;
