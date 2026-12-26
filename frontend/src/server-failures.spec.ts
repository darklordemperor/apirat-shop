import { vi } from 'vitest';
import { ServerFailures } from './server-failures';
import { SourcePositions } from './source-positions';

describe('ServerFailures', () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('sends the same error once a minute, as if it came from a browser', () => {
    vi.useFakeTimers();
    const fetchMock = vi.fn().mockImplementation(async () => new Response());
    vi.stubGlobal('fetch', fetchMock);
    const failures = new ServerFailures(
      new URL('http://gateway:8080'),
      new SourcePositions('none'),
    );
    const failure = { page: 'products/:slug', message: 'x is undefined', stack: 'at y' };
    failures.report(failure);
    failures.report(failure);
    failures.report({ ...failure, message: 'another' });
    expect(fetchMock).toHaveBeenCalledTimes(2);

    const [url, options] = fetchMock.mock.calls[0];
    expect(String(url)).toBe('http://gateway:8080/api/v1/browser-reports');
    expect(options.headers.Cookie).toBe(`XSRF-TOKEN=${options.headers['X-XSRF-TOKEN']}`);
    expect(JSON.parse(options.body).failures).toEqual([
      { page: 'server/products/:slug', message: 'x is undefined', stack: 'at y' },
    ]);

    vi.advanceTimersByTime(61_000);
    failures.report(failure);
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });
});
