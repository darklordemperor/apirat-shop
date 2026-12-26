import { readFileSync } from 'node:fs';
import { SourceMap } from 'node:module';
import { join } from 'node:path';

/** Reading one takes time and memory, and most errors come from few files. */
const MAX_MAPS = 20;

/** Such as `https://shop.example/en/chunk-ABC.js:1:2345`. Short parts only: anybody can send such a text. */
const IN_BROWSER = /https?:\/\/[^\s/()"']{1,100}\/((?:en\/)?[\w-]{1,60}\.js):(\d{1,9}):(\d{1,9})/g;
/** Such as `file:///app/dist/frontend/server/chunk-ABC.mjs:1:2345`. */
const ON_SERVER = /file:\/\/\S+?\/(server\/(?:en\/)?[\w-]+\.mjs):(\d+):(\d+)/g;

/**
 * Turns the positions in the built files, which nobody can read, into those in the code. The maps for it come from the
 * same build (move-maps.mjs); a position in another build stays as it is.
 */
export class SourcePositions {
  private readonly maps = new Map<string, SourceMap | null>();

  constructor(private readonly folder: string) {}

  ofBrowser(text: string): string {
    return this.translate(text, IN_BROWSER, 'browser/');
  }

  ofServer(text: string): string {
    return this.translate(text, ON_SERVER, '');
  }

  private translate(text: string, positions: RegExp, prefix: string): string {
    return text.replace(positions, (position, file: string, line: string, column: string) => {
      // Both count from one, and the map from zero
      const entry = this.mapOf(prefix + file)?.findEntry(Number(line) - 1, Number(column) - 1);
      return entry && 'originalSource' in entry && entry.originalSource
        ? `${entry.originalSource.replace(/^(?:\.\.?\/)+/, '')}:${entry.originalLine + 1}:${entry.originalColumn + 1}`
        : position;
    });
  }

  private mapOf(file: string): SourceMap | null {
    let map = this.maps.get(file);
    if (map === undefined) {
      map = this.read(file);
    }
    // The ones that were not used for the longest time go first
    this.maps.delete(file);
    this.maps.set(file, map);
    if (this.maps.size > MAX_MAPS) {
      this.maps.delete(this.maps.keys().next().value!);
    }
    return map;
  }

  private read(file: string): SourceMap | null {
    try {
      return new SourceMap(JSON.parse(readFileSync(join(this.folder, `${file}.map`), 'utf8')));
    } catch {
      return null;
    }
  }
}
