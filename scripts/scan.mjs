// Looks for known serious vulnerabilities that a newer version fixes, and fails when there is one.
//
//   node scripts/scan.mjs packages     npm packages, also those that only build or test
//   node scripts/scan.mjs images       the images of the shop with their Java libraries. Build them first:
//                                      docker compose --profile app --profile backup build
//
// Exceptions go into .trivyignore.
import { spawnSync } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { DOCKER } from './docker.mjs';

/** Pinned to the content, not only to the tag, which somebody could move. */
const TRIVY =
  'aquasec/trivy:0.77.0@sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36';
const ROOT = fileURLToPath(new URL('..', import.meta.url));

function docker(args, stdio = 'inherit') {
  const { status, stdout, error } = spawnSync(DOCKER, args, {
    cwd: ROOT,
    encoding: 'utf8',
    stdio,
  });
  if (error) {
    throw error;
  }
  return { ok: status === 0, stdout };
}

function trivy(kind, folder, ...target) {
  return docker([
    'run',
    '--rm',
    '-v',
    'apirat-trivy-cache:/root/.cache',
    '-v',
    `${join(ROOT, '.trivyignore')}:/.trivyignore:ro`,
    '-v',
    `${folder}:/scan:ro`,
    TRIVY,
    kind,
    '--scanners',
    'vuln',
    '--severity',
    'HIGH,CRITICAL',
    '--ignore-unfixed',
    '--ignorefile',
    '/.trivyignore',
    '--exit-code',
    '1',
    '--no-progress',
    '--quiet',
    ...target,
  ]).ok;
}

function scanImages() {
  const { stdout } = docker(
    ['compose', '--profile', 'app', '--profile', 'backup', 'config', '--format', 'json'],
    ['ignore', 'pipe', 'inherit'],
  );
  const { name, services } = JSON.parse(stdout);
  // Two services can share an image
  const images = new Set(
    Object.entries(services)
      .filter(([, service]) => service.build)
      .map(([service, { image }]) => image ?? `${name}-${service}`),
  );
  const folder = mkdtempSync(join(tmpdir(), 'scan-'));
  try {
    // From a file, so that the scanner needs no access to Docker itself
    return [...images].filter((image) => {
      console.log(`\n== ${image}`);
      const saved = docker(['save', image, '-o', join(folder, 'image.tar')]).ok;
      return !saved || !trivy('image', folder, '--input', '/scan/image.tar');
    });
  } finally {
    rmSync(folder, { recursive: true, force: true });
  }
}

const what = process.argv[2];
let failed;
if (what === 'packages') {
  failed = trivy(
    'fs',
    join(ROOT, 'frontend'),
    '--include-dev-deps',
    '--skip-dirs',
    '/scan/node_modules',
    '/scan',
  )
    ? []
    : ['frontend packages'];
} else if (what === 'images') {
  failed = scanImages();
} else {
  console.error('Usage: node scripts/scan.mjs packages | images');
  process.exit(2);
}
if (failed.length > 0) {
  console.error(`\nVulnerable, or not scanned: ${failed.join(', ')}`);
  process.exitCode = 1;
}
