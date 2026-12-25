// Fails unless every alert has a section in docs/runbook.md, and every section still has its alert.
import { readFileSync } from 'node:fs';

const read = (path) => readFileSync(new URL(`../${path}`, import.meta.url), 'utf8');
const names = (text, pattern) => [...text.matchAll(pattern)].map(([, name]) => name);

const alerts = ['alerts.yml', 'slo.yml'].flatMap((file) =>
  names(read(`docker/prometheus/${file}`), /^\s*- alert: (\w+)/gm),
);
const sections = names(read('docs/runbook.md'), /^### (\w+)/gm);
const missing = alerts.filter((name) => !sections.includes(name));
const stale = sections.filter((name) => !alerts.includes(name));

if (alerts.length === 0 || missing.length > 0 || stale.length > 0) {
  console.error('Alerts without a section:', missing, 'Sections without an alert:', stale);
  process.exitCode = 1;
} else {
  console.log(`All ${alerts.length} alerts have a section`);
}
