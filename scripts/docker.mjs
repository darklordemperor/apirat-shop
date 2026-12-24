// Where the scripts find Docker. They do not search PATH, because a folder in it may be writable by other programs.
import { spawnSync } from 'node:child_process';
import { existsSync } from 'node:fs';

const PLACES = [
  'C:/Program Files/Docker/Docker/resources/bin/docker.exe',
  '/usr/bin/docker',
  '/usr/local/bin/docker',
  '/opt/homebrew/bin/docker',
  '/snap/bin/docker',
];

/** The full path of the Docker command line. */
export const DOCKER = PLACES.find((place) => existsSync(place));

if (!DOCKER) {
  throw new Error(
    `Docker is in none of these places, see scripts/docker.mjs: ${PLACES.join(', ')}`,
  );
}

/** The PostgreSQL that takes writes: with compose.ha.yaml that can be the standby. */
export function mainDatabase(root) {
  const isMain = (service) =>
    spawnSync(
      DOCKER,
      [
        'compose',
        'exec',
        '-T',
        service,
        'psql',
        '-U',
        'postgres',
        '-Atc',
        'SELECT pg_is_in_recovery()',
      ],
      { cwd: root, encoding: 'utf8' },
    ).stdout?.trim() === 'f';
  return ['postgres', 'postgres-standby'].find(isMain) ?? 'postgres';
}
