import { routes } from './app.routes';
import { serverRoutes } from './app.routes.server';

describe('serverRoutes', () => {
  it('knows every page, because the server answers 404 for all others', () => {
    const known = serverRoutes.map((route) => route.path.replace(/\/\*\*$/, ''));
    const pages = routes.map((route) => route.path ?? '').filter((path) => path !== '**');
    const missing = pages.filter(
      (path) => !known.includes(path) && !known.includes(path.split('/')[0]),
    );
    expect(missing).toEqual([]);
  });
});
