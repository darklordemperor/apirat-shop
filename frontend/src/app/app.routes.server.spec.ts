import { Routes } from '@angular/router';
import { routes } from './app.routes';
import { serverRoutes } from './app.routes.server';

/** The first part of the path of every page, also of those that share a layout without a path. */
function firstParts(pages: Routes): string[] {
  return pages.flatMap(({ path, children }) =>
    path === '' && children ? firstParts(children) : [(path ?? '').split('/')[0]],
  );
}

describe('serverRoutes', () => {
  it('knows every page, because the server answers 404 for all others', () => {
    const known = new Set(serverRoutes.map(({ path }) => path.split('/')[0]));
    expect(firstParts(routes).filter((part) => !known.has(part))).toEqual([]);
  });
});
