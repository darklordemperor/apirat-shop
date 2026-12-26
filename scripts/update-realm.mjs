// Gives a running development Keycloak the realm settings of docker/keycloak/realm-export.json. Keycloak reads that
// file only into an empty database, so later changes to it need this.
//
//   docker compose up -d
//   node scripts/update-realm.mjs
//
// Only the settings of the realm itself are changed: accounts, roles and clients stay as they are. A public server
// (DEPLOY.md) keeps its mail server too, and takes every code of an authenticator app only once.
import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { DOCKER } from './docker.mjs';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
const { realm, roles, defaultRoles, clients, users, ...settings } = JSON.parse(
  readFileSync(new URL('../docker/keycloak/realm-export.json', import.meta.url), 'utf8'),
);

if (existsSync(new URL('../production/realm.json', import.meta.url))) {
  delete settings.smtpServer;
  settings.otpPolicyCodeReusable = false;
}

const KCADM = `
kcadm=/opt/keycloak/bin/kcadm.sh
config=$(mktemp)
trap 'rm -f "$config"' EXIT
$kcadm config credentials --config "$config" --server http://localhost:8080 --realm master \\
  --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" &&
$kcadm update realms/${realm} --config "$config" -f -`;

const result = spawnSync(DOCKER, ['compose', 'exec', '-T', 'keycloak', 'sh', '-c', KCADM], {
  cwd: ROOT,
  input: JSON.stringify(settings),
  encoding: 'utf8',
});
if (result.status !== 0) {
  console.error(result.stderr || result.error || result.stdout);
  process.exit(1);
}
console.log(`Realm ${realm}: ${Object.keys(settings).join(', ')}`);
