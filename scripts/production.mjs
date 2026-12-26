// Prepares a public server, see DEPLOY.md.
//
//   node scripts/production.mjs init --shop shop.example.com --login login.example.com --email you@example.com
//   node scripts/production.mjs make-admin <username>
//
// The first one writes .env with new passwords and production/realm.json. It never replaces a .env: the databases
// keep the passwords they started with.
import { spawnSync } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
const ENV_FILE = join(ROOT, '.env');
const HOST = /^(?=.{4,253}$)([a-z0-9]([a-z0-9-]*[a-z0-9])?\.)+[a-z0-9-]*[a-z0-9]$/;
/** Never starts like an option of a program. */
const USERNAME = /^[\p{L}\p{N}_][\p{L}\p{N}._@+-]{0,254}$/u;
const SECRETS = [
  'POSTGRES_SUPERUSER_PASSWORD',
  ...['KEYCLOAK', 'USER', 'CATALOG', 'INVENTORY', 'ORDER', 'PAYMENT'].map(
    (name) => `${name}_DB_PASSWORD`,
  ),
  'METRICS_DB_PASSWORD',
  'REDIS_PASSWORD',
  'S3_ACCESS_KEY',
  'S3_SECRET_KEY',
  'KEYCLOAK_ADMIN_PASSWORD',
  'OAUTH_KEYCLOAK_CLIENT_SECRET',
  'KEYCLOAK_USER_ADMIN_CLIENT_SECRET',
];

function init({ shop, login, email }) {
  if (!HOST.test(shop ?? '') || !HOST.test(login ?? '') || shop === login) {
    throw new Error(
      '--shop and --login must be two different host names, such as shop.example.com',
    );
  }
  if (!/^[^\s@]+@[^\s@]+$/.test(email ?? '')) {
    throw new Error('--email must be an address that hears about problems with the certificates');
  }
  if (existsSync(ENV_FILE)) {
    throw new Error(
      '.env exists already. The databases only know the passwords in it, so it stays as it is',
    );
  }
  mkdirSync(join(ROOT, 'production'), { recursive: true });
  writeFileSync(
    join(ROOT, 'production', 'realm.json'),
    `${JSON.stringify(productionRealm(), null, 2)}\n`,
  );
  const lines = [
    '# Made by scripts/production.mjs. Keep a copy in a safe place: without it the data cannot be read again.',
    'COMPOSE_PROJECT_NAME=apirat-shop',
    'COMPOSE_PATH_SEPARATOR=:',
    'COMPOSE_FILE=compose.yaml:compose.production.yaml',
    'COMPOSE_PROFILES=app,backup,alerts',
    '# scripts/deploy.sh writes the version that runs',
    'IMAGE_PREFIX=apirat-shop-',
    'IMAGE_TAG=latest',
    `SHOP_HOST=${shop}`,
    `LOGIN_HOST=${login}`,
    `ACME_EMAIL=${email}`,
    '# Hears about problems of the shop',
    `ALERT_EMAIL=${email}`,
    '# From your email provider. Without it nobody can confirm an account',
    'SMTP_HOST=',
    'SMTP_PORT=587',
    'SMTP_USER=',
    'SMTP_PASSWORD=',
    `MAIL_FROM=no-reply@${shop}`,
    ...SECRETS.map((name) => `${name}=${randomBytes(24).toString('hex')}`),
  ];
  writeFileSync(ENV_FILE, `${lines.join('\n')}\n`, { mode: 0o600 });
  console.log('Wrote .env and production/realm.json. Now fill in SMTP_* in .env');
}

/** The realm of development, without its accounts. Keycloak reads the values from its environment. */
function productionRealm() {
  const realm = JSON.parse(readFileSync(join(ROOT, 'docker/keycloak/realm-export.json'), 'utf8'));
  const origin = 'https://${SHOP_HOST}';
  const clients = {
    'apirat-gateway': {
      secret: '${OAUTH_KEYCLOAK_CLIENT_SECRET}',
      redirectUris: [`${origin}/login/oauth2/code/keycloak`],
      webOrigins: [origin],
    },
    'apirat-user-admin': { secret: '${KEYCLOAK_USER_ADMIN_CLIENT_SECRET}' },
  };
  return {
    ...realm,
    // Tests log in several times with one code; nobody else needs that
    otpPolicyCodeReusable: false,
    smtpServer: {
      ...realm.smtpServer,
      host: '${SMTP_HOST}',
      port: '${SMTP_PORT}',
      from: '${MAIL_FROM}',
      auth: 'true',
      user: '${SMTP_USER}',
      password: '${SMTP_PASSWORD}',
      starttls: 'true',
    },
    users: realm.users.filter((user) => user.serviceAccountClientId),
    clients: realm.clients.map((client) => {
      const changes = clients[client.clientId];
      if (!changes) {
        throw new Error(`The client ${client.clientId} has no settings for production yet`);
      }
      const attributes = client.attributes && {
        ...client.attributes,
        'post.logout.redirect.uris': `${origin}/*`,
      };
      return { ...client, ...changes, ...(attributes && { attributes }) };
    }),
  };
}

async function makeAdmin(username) {
  if (!username) {
    throw new Error('Whom? The account must exist already');
  }
  if (!USERNAME.test(username)) {
    throw new Error('This is not a username');
  }
  const { DOCKER } = await import('./docker.mjs');
  const command = `
kcadm=/opt/keycloak/bin/kcadm.sh
config=$(mktemp)
trap 'rm -f "$config"' EXIT
$kcadm config credentials --config "$config" --server http://localhost:8080 --realm master \\
  --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" &&
$kcadm add-roles --config "$config" -r apirat-shop --uusername "$1" --rolename ADMIN`;
  const { status } = spawnSync(
    DOCKER,
    ['compose', 'exec', '-T', 'keycloak', 'sh', '-c', command, 'sh', username],
    { cwd: ROOT, stdio: 'inherit' },
  );
  if (status !== 0) {
    throw new Error('Keycloak did not accept it');
  }
  console.log(`${username} is an administrator after the next login`);
}

try {
  const { positionals, values } = parseArgs({
    allowPositionals: true,
    options: { shop: { type: 'string' }, login: { type: 'string' }, email: { type: 'string' } },
  });
  if (positionals[0] === 'init') {
    init(values);
  } else if (positionals[0] === 'make-admin') {
    await makeAdmin(positionals[1]);
  } else {
    throw new Error('Use init or make-admin, see the top of this file');
  }
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
