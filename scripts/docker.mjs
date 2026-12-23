// Where the scripts find Docker. They do not search PATH, because a folder in it may be writable by other programs.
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
  throw new Error(`Docker is in none of these places, see scripts/docker.mjs: ${PLACES.join(', ')}`);
}
