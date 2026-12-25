// Saves all databases and the uploaded pictures of the shop to a folder, and brings them back.
//
//   node scripts/database.mjs backup                      to backups/<time>
//   node scripts/database.mjs at "2026-12-24 10:29:59+07"  the databases of that moment, to backups/at-<time>
//   node scripts/database.mjs restore backups/<time> --replace
//
// "at" works where PostgreSQL archives every change (compose.production.yaml).
// The shop can go on during a backup (docker/backup/backup.sh, which also makes one every night with the profile
// "backup"). Stop the services and Keycloak before a restore: it refuses to start while one of them is connected.
// Backups contain personal data and password hashes: keep them out of Git and share them with nobody.
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { createReadStream, existsSync, readdirSync } from 'node:fs';
import { basename, dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';
import { DOCKER, mainDatabase } from './docker.mjs';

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

let service;
/** Runs a program in the container of PostgreSQL; `input` is a stream. Returns what it printed. */
const run = (command, streams) => {
  service ??= mainDatabase(ROOT);
  return compose(['exec', '-T', service, ...command], command[0], streams);
};

async function compose(args, name, { input } = {}) {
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
  child.stdout.on('data', (data) => (printed += data));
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

/** How backups had the pictures until 2026: the files of the storage itself. */
const OLD_PICTURES = 'pictures.tar';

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
  await compose(['build', '--quiet', 'backup'], 'backup');
  console.log((await compose(['run', '--rm', '-T', 'backup', 'once'], 'backup')).trim());
}

/** As a backup without pictures, which can be looked into, or restored like any other. */
async function saveAsAt(text) {
  if (!/(Z|[+-]\d{2}(:?\d{2})?)$/i.test(text)) {
    throw new Error('Say the time zone too, for example "2026-12-24 10:29:59+07"');
  }
  // JavaScript wants the minutes of the zone
  const moment = new Date(text.replace(/([+-]\d{2})$/, '$1:00'));
  if (Number.isNaN(moment.getTime()) || moment > new Date()) {
    throw new Error(`${text} is not a time in the past`);
  }
  const utc = moment.toISOString().slice(0, 19).replace('T', ' ');
  await compose(['build', '--quiet', 'backup'], 'backup');
  console.log(
    (await compose(['--progress', 'quiet', 'run', '--rm', '-T', 'backup', 'at', utc], 'at')).trim(),
  );
}

/** Only folders directly in backups/ or in backups/auto/, so a wrong path never reads anything else. */
function backupFolder(path) {
  const folder = resolve(path);
  const parent = [BACKUPS, join(BACKUPS, 'auto')].find(
    (one) => relative(one, dirname(folder)) === '',
  );
  if (!parent) {
    throw new Error(`Copy the backup into ${BACKUPS} first`);
  }
  // The name as it is on the disk, not as it was typed: it becomes an argument of the programs below
  const name = readdirSync(parent).find((one) => one === basename(folder));
  if (!name) {
    throw new Error(`There is no backup ${folder}`);
  }
  return join(parent, name);
}

/**
 * Databases saved while the shop was running may differ by the events that were on their way. The ones of the last
 * minutes go out again; whoever has handled one already knows its id.
 */
const RESEND = `UPDATE outbox_events SET published_at = NULL
  WHERE created_at > (SELECT max(created_at) FROM outbox_events) - interval '10 minutes'`;

async function restorePictures(folder) {
  const pictures = join(folder, 'pictures');
  if (existsSync(pictures)) {
    const inContainer = `/backups/${relative(BACKUPS, pictures).replaceAll('\\', '/')}`;
    const command = 'rclone mkdir "shop:$S3_BUCKET" && rclone sync --quiet "$1" "shop:$S3_BUCKET"';
    await compose(['build', '--quiet', 'backup'], 'pictures');
    await compose(
      [
        'run',
        '--rm',
        '-T',
        // A backup that was copied back may belong to anybody
        '--user',
        'root',
        '--entrypoint',
        'sh',
        'backup',
        '-c',
        `export RCLONE_CONFIG_SHOP_TYPE=s3 RCLONE_CONFIG_SHOP_PROVIDER=Other; ${command}`,
        'sh',
        inContainer,
      ],
      'pictures',
    );
  } else if (existsSync(join(folder, OLD_PICTURES))) {
    await withPictureFiles(
      'rm -rf /data/.new && mkdir /data/.new && tar -C /data/.new -xf - && ' +
        'find /data -mindepth 1 -maxdepth 1 ! -name .new -exec rm -rf {} + && ' +
        'find /data/.new -mindepth 1 -maxdepth 1 -exec mv {} /data/ ";" && rmdir /data/.new',
      { input: createReadStream(join(folder, OLD_PICTURES)) },
    );
  } else {
    console.log('Pictures: none in this backup, those of today stay');
    return;
  }
  console.log('Pictures: replaced');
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
    if (name !== 'keycloak_db') {
      await sql(`${name}_new`, RESEND);
    }
    console.log(`${name}: read`);
  }
  await restorePictures(folder);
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
  } else if (action === 'at' && folder) {
    await saveAsAt(folder);
  } else if (action === 'restore' && folder) {
    await restore(backupFolder(folder), values.replace);
  } else {
    throw new Error(
      'Usage: node scripts/database.mjs backup | at <time> | restore <folder> --replace',
    );
  }
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
