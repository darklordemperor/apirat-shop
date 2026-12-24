/**
 * Runs after `ng build`. Source maps say which line of the code an error comes from. They leave the folder that browsers
 * can read, and the server finds them in dist/frontend/maps (src/source-positions.ts).
 */
import { globSync, mkdirSync, renameSync, rmSync } from 'node:fs';
import { dirname, join } from 'node:path';

const DIST = 'dist/frontend';
const MAPS = join(DIST, 'maps');

rmSync(MAPS, { recursive: true, force: true });
const files = globSync('{browser,server}/**/*.map', { cwd: DIST });
for (const file of files) {
  mkdirSync(dirname(join(MAPS, file)), { recursive: true });
  renameSync(join(DIST, file), join(MAPS, file));
}
console.log(`Moved ${files.length} source maps out of reach of browsers`);
