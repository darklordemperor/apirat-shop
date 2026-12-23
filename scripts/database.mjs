// Saves all databases and the uploaded pictures of the shop to a folder, and brings them back.
//
//   node scripts/database.mjs backup                      to backups/<time>
//   node scripts/database.mjs restore backups/<time> --replace
//
// Stop the services and Keycloak before both, so that the databases fit together. A restore refuses to start while
// one of them is connected. Backups contain personal data and password hashes: keep them out of Git and share them
// with nobody. Events that wait in Kafka are not part of a backup.
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import {
  createReadStream,
  createWriteStream,
  existsSync,
  mkdirSync,
  renameSync,
  statSync,
} from 'node:fs';
import { basename, dirname, join, relative, resolve } from 'node:path';
import { pipeline } from 'node:stream/promises';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';
import { DOCKER } from './docker.mjs';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
/** Database and owner, as in docker/postgres/init-multi-db.sh. */
const DATABASES = {
  keycloak_db: 'keycloak_svc',
  user_db: 'user_svc',
  catalog_db: 'catalog_svc',
  inventory_db: 'inventory_svc',
  order_db: 'order_svc',
  payment_db: 'payment_svc',
};
const NAMES = Object.keys(DATABASES);
const BACKUPS = join(ROOT, 'backups');

/** Runs a program in the container of PostgreSQL; `input` and `output` are streams. Returns what it printed. */
const run = (command, streams) => compose(['exec', '-T', 'postgres', ...command], command[0], streams);

async function compose(args, name, { input, output } = {}) {
  const child = spawn(DOCKER, ['compose', ...args], { cwd: ROOT });
  const closed = once(child, 'close');
  let printed = '';
  let errors = '';
  child.stderr.on('data', (data) => (errors += data));
  // A program that stops early closes its input; its own message says more
  child.stdin.on('error', () => undefined);
  if (input) {
    input.pipe(child.stdin);
  } else {
    child.stdin.end();
  }
  if (output) {
    await pipeline(child.stdout, output);
  } else {
    child.stdout.on('data', (data) => (printed += data));
  }
  const [code] = await closed;
  if (code !== 0) {
    throw new Error(`${name} failed: ${errors.trim() || `exit code ${code}`}`);
  }
  return printed;
}

const sql = (database, ...statements) =>
  run([
    'psql',
    '-U',
    'postgres',
    '-d',
    database,
    '-v',
    'ON_ERROR_STOP=1',
    '-qAt',
    ...statements.flatMap((statement) => ['-c', statement]),
  ]);

const connected = async () =>
  (
    await sql(
      'postgres',
      `SELECT DISTINCT datname FROM pg_stat_activity WHERE datname IN (${NAMES.map((name) => `'${name}'`)})`,
    )
  )
    .split('\n')
    .filter(Boolean);

const PICTURES = 'pictures.tar';

/** The storage rests meanwhile, so that its files fit together. */
async function withPictureFiles(command, streams) {
  await compose(['stop', 'storage'], 'storage');
  try {
    await compose(
      ['run', '--rm', '-T', '--no-deps', '--entrypoint', 'sh', 'storage', '-c', command],
      'pictures',
      streams,
    );
  } finally {
    await compose(['up', '-d', '--wait', 'storage'], 'storage');
  }
}

const fileOf = (folder, name) => join(folder, `${name}.dump`);

async function backup() {
  const busy = await connected();
  if (busy.length > 0) {
    console.warn(`Still in use: ${busy.join(', ')}. The databases may not fit together exactly.`);
  }
  const time = new Date().toISOString().slice(0, 19).replaceAll(':', '-');
  const folder = join(BACKUPS, time);
  // Gets its name at the end, so an interrupted backup never looks like a complete one
  const unfinished = `${folder}.unfinished`;
  mkdirSync(unfinished, { recursive: true });
  for (const name of NAMES) {
    const file = fileOf(unfinished, name);
    await run(['pg_dump', '-U', 'postgres', '-Fc', name], {
      output: createWriteStream(file),
    });
    await run(['pg_restore', '--list'], { input: createReadStream(file) });
    console.log(`${name}: ${Math.ceil(statSync(file).size / 1024)} KB`);
  }
  const pictures = join(unfinished, PICTURES);
  await withPictureFiles('tar -C /data -cf - .', { output: createWriteStream(pictures) });
  console.log(`Pictures: ${Math.ceil(statSync(pictures).size / 1024)} KB`);
  renameSync(unfinished, folder);
  console.log(`Saved to ${folder}`);
}

/** Only folders directly in backups/, so a wrong path never reads anything else. */
function backupFolder(path) {
  const folder = resolve(path);
  if (relative(BACKUPS, dirname(folder)) !== '') {
    throw new Error(`Copy the backup into ${BACKUPS} first`);
  }
  return join(BACKUPS, basename(folder));
}

/** Fills new databases first and swaps them at the end: a broken backup leaves the current data as it is. */
async function restore(folder, replace) {
  const missing = NAMES.filter((name) => !existsSync(fileOf(folder, name)));
  if (missing.length > 0) {
    throw new Error(`Not a complete backup, missing: ${missing.join(', ')}`);
  }
  if (!replace) {
    throw new Error('This replaces all current data. Add --replace if that is what you want.');
  }
  const busy = await connected();
  if (busy.length > 0) {
    throw new Error(`Stop the services and Keycloak first. Still in use: ${busy.join(', ')}`);
  }
  for (const [name, owner] of Object.entries(DATABASES)) {
    await sql(
      'postgres',
      `DROP DATABASE IF EXISTS ${name}_new`,
      `CREATE DATABASE ${name}_new OWNER ${owner}`,
      `REVOKE CONNECT ON DATABASE ${name}_new FROM PUBLIC`,
      `GRANT CONNECT, TEMP ON DATABASE ${name}_new TO ${owner}`,
    );
    await run(['pg_restore', '-U', 'postgres', '-d', `${name}_new`, '--exit-on-error'], {
      input: createReadStream(fileOf(folder, name)),
    });
    console.log(`${name}: read`);
  }
  const pictures = join(folder, PICTURES);
  if (existsSync(pictures)) {
    await withPictureFiles(
      'rm -rf /data/.new && mkdir /data/.new && tar -C /data/.new -xf - && ' +
        'find /data -mindepth 1 -maxdepth 1 ! -name .new -exec rm -rf {} + && ' +
        'find /data/.new -mindepth 1 -maxdepth 1 -exec mv {} /data/ ";" && rmdir /data/.new',
      { input: createReadStream(pictures) },
    );
    console.log('Pictures: replaced');
  } else {
    console.log('Pictures: none in this backup, those of today stay');
  }
  // One transaction, so never a mixture of old and new
  await sql(
    'postgres',
    [
      'BEGIN',
      ...NAMES.flatMap((name) => [
        `ALTER DATABASE ${name} RENAME TO ${name}_old`,
        `ALTER DATABASE ${name}_new RENAME TO ${name}`,
      ]),
      'COMMIT',
    ].join('; '),
  );
  for (const name of NAMES) {
    await sql('postgres', `DROP DATABASE ${name}_old`);
  }
  console.log('Restored. Start Keycloak and the services again.');
}

const { positionals, values } = parseArgs({
  allowPositionals: true,
  options: { replace: { type: 'boolean', default: false } },
});
const [action, folder] = positionals;
try {
  if (action === 'backup' && !folder) {
    await backup();
  } else if (action === 'restore' && folder) {
    await restore(backupFolder(folder), values.replace);
  } else {
    throw new Error('Usage: node scripts/database.mjs backup | restore <folder> --replace');
  }
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
