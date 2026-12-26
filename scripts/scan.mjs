// Looks for known serious vulnerabilities that a newer version fixes and for secrets that were written into a file,
// and fails when there is one.
//
//   node scripts/scan.mjs secrets      passwords, keys and tokens in the files that Git holds or would take in
//   node scripts/scan.mjs packages     npm packages, also those that only build or test
//   node scripts/scan.mjs images       the images of the shop with their Java libraries. Build them first:
//                                      docker compose --profile app --profile backup build
//
// Exceptions go into .trivyignore.
import { spawnSync } from 'node:child_process';
import { cpSync, existsSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { DOCKER } from './docker.mjs';

/** Pinned to the content, not only to the tag, which somebody could move. */
const TRIVY =
  'aquasec/trivy:0.77.0@sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36';
const ROOT = fileURLToPath(new URL('..', import.meta.url));
/** By its full path and not from PATH, for the same reason as Docker: see docker.mjs. */
const GIT = [
  'C:/Program Files/Git/cmd/git.exe',
  '/usr/bin/git',
  '/usr/local/bin/git',
  '/opt/homebrew/bin/git',
].find((place) => existsSync(place));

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

const VULNERABILITIES = ['--scanners', 'vuln', '--severity', 'HIGH,CRITICAL', '--ignore-unfixed'];
/** Asks no Maven repository about the projects, which has nothing to do with secrets. */
const SECRETS = [
  '--scanners',
  'secret',
  '--offline-scan',
  '--secret-config',
  '/scan/docker/trivy-secret.yaml',
];

function trivy(kind, looksFor, folder, ...target) {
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
    ...looksFor,
    '--ignorefile',
    '/.trivyignore',
    '--exit-code',
    '1',
    '--no-progress',
    '--quiet',
    ...target,
  ]).ok;
}

/** Not the folder itself: .env and backups are secret and may be there, as Git leaves them out. */
function scanSecrets() {
  if (!GIT) {
    throw new Error('Git is in none of the places that scripts/scan.mjs knows');
  }
  const { status, stdout } = spawnSync(
    GIT,
    ['ls-files', '-z', '--cached', '--others', '--exclude-standard'],
    { cwd: ROOT, encoding: 'utf8' },
  );
  if (status !== 0) {
    throw new Error('git ls-files failed');
  }
  const folder = mkdtempSync(join(tmpdir(), 'scan-'));
  try {
    stdout
      .split('\0')
      .filter((file) => file && existsSync(join(ROOT, file)))
      .forEach((file) => cpSync(join(ROOT, file), join(folder, file)));
    return trivy('fs', SECRETS, folder, '/scan') ? [] : ['files with secrets'];
  } finally {
    rmSync(folder, { recursive: true, force: true });
  }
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
      return !saved || !trivy('image', VULNERABILITIES, folder, '--input', '/scan/image.tar');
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
    VULNERABILITIES,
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
} else if (what === 'secrets') {
  failed = scanSecrets();
} else {
  console.error('Usage: node scripts/scan.mjs packages | images | secrets');
  process.exit(2);
}
if (failed.length > 0) {
  console.error(`\nFound something, or not scanned: ${failed.join(', ')}`);
  process.exitCode = 1;
}
