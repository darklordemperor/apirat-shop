// Starts a new version while customers go on shopping: every service gets its new container first, and only when that
// one is healthy does an old one end. When a new container does not become healthy, the old ones stay.
//
//   node scripts/update.mjs          after "docker compose pull", or "docker compose --profile app build"
//
// COMPOSE_FILE has to name compose.production.yaml or compose.ha.yaml: in the development setup every container has a
// fixed name and port, so there cannot be two of them. A service needs its memory twice for about half a minute.
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { fileURLToPath } from 'node:url';
import { DOCKER } from './docker.mjs';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
/** Who answers comes before who asks, so that a new one never asks for something that is not there yet. */
const SERVICES = [
  'user-service',
  'catalog-service',
  'inventory-service',
  'mock-payment-service',
  'order-service',
  'api-gateway',
  'frontend',
];
/** What an old container may still need for the requests that it has begun. */
const FINISH_SECONDS = 40;
/** Others remember its address for 2 seconds. */
const FOUND_BY_ALL_MS = 5_000;
const HEALTHY_SECONDS = 180;

async function docker(...args) {
  const child = spawn(DOCKER, args, { cwd: ROOT, stdio: ['ignore', 'pipe', 'pipe'] });
  let printed = '';
  let errors = '';
  child.stdout.on('data', (data) => (printed += data));
  child.stderr.on('data', (data) => (errors += data));
  const [code] = await once(child, 'close');
  if (code !== 0) {
    throw new Error(errors.trim().split('\n').slice(-5).join('\n') || `docker ${args[0]}: ${code}`);
  }
  return printed.trim();
}

const lines = (text) => text.split('\n').filter(Boolean);
let profiles = [];
const compose = (...args) => docker('compose', ...profiles, ...args);

async function containersOf(service) {
  const ids = lines(await compose('ps', '-q', service));
  return ids.length === 0 ? [] : JSON.parse(await docker('inspect', ...ids));
}

/** Another image, or other settings in the files of Compose. */
async function outdated(service, image) {
  const [wanted, hash] = await Promise.all([
    docker('image', 'inspect', '-f', '{{.Id}}', image),
    compose('config', '--hash', service),
  ]);
  return (await containersOf(service)).filter(
    ({ Image, Config }) =>
      Image !== wanted || Config.Labels['com.docker.compose.config-hash'] !== hash.split(/\s+/)[1],
  );
}

async function replace(service, old) {
  const before = new Set((await containersOf(service)).map(({ Id }) => Id));
  try {
    await compose(
      ...['up', '-d', '--no-deps', '--no-build', '--no-recreate'],
      ...['--scale', `${service}=${before.size + 1}`],
      ...['--wait', '--wait-timeout', String(HEALTHY_SECONDS), service],
    );
  } catch (error) {
    for (const { Id } of await containersOf(service)) {
      if (!before.has(Id)) {
        console.error(await docker('logs', '--tail', '30', Id));
        await docker('rm', '-f', Id);
      }
    }
    throw new Error(`${service} did not become healthy, the old one goes on. ${error.message}`);
  }
  await new Promise((resolve) => setTimeout(resolve, FOUND_BY_ALL_MS));
  await docker('stop', '-t', String(FINISH_SECONDS), old.Id);
  await docker('rm', old.Id);
}

async function update() {
  // Naming a profile replaces those in .env, and then the backups and alerts would stay in their old version
  if (!lines(await compose('config', '--services')).includes('frontend')) {
    profiles = ['--profile', 'app'];
  }
  const { services } = JSON.parse(await compose('config', '--format', 'json'));
  const fixed = SERVICES.filter((service) => services[service].container_name);
  if (fixed.length > 0) {
    throw new Error('Only with compose.production.yaml or compose.ha.yaml in COMPOSE_FILE');
  }
  const running = await Promise.all(SERVICES.map((service) => containersOf(service)));
  if (running.every((containers) => containers.length === 0)) {
    console.log('Nothing is running yet, starting everything');
  } else {
    // Databases and the like cannot run twice. They start again only when something about them has changed
    const others = Object.keys(services).filter((service) => !SERVICES.includes(service));
    // Without those they depend on: the proxy would start all services again at once
    await compose('up', '-d', '--no-deps', '--no-build', '--wait', ...others);
    for (const service of SERVICES) {
      const old = await outdated(service, services[service].image);
      for (const container of old) {
        await replace(service, container);
        console.log(`${service}: ${container.Name.slice(1)} replaced`);
      }
    }
  }
  // What did not run, and nothing that belongs to an earlier version
  await compose('up', '-d', '--no-build', '--no-recreate', '--remove-orphans', '--wait');
}

try {
  await update();
  console.log('Everything runs in the new version');
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
