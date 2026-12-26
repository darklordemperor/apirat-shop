import { PageStore, RenderedPage } from './page-store';

const page = (html: string, status = 200): RenderedPage => ({ status, headers: {}, html });

describe('PageStore', () => {
  let time: number;
  let rendered: number;
  let store: PageStore;
  const render = async () => page(`page ${++rendered}`);
  const never = () => new Promise<RenderedPage>(() => undefined);

  beforeEach(() => {
    time = 0;
    rendered = 0;
    store = new PageStore({
      keepMs: 5_000,
      keepWhenBusyMs: 60_000,
      maxPages: 2,
      maxRendering: 2,
      now: () => time,
    });
  });

  it('gives visitors the same page for a while', async () => {
    expect(await store.get('/', false, render)).toEqual(page('page 1'));
    time = 4_999;
    expect(await store.get('/', false, render)).toEqual(page('page 1'));
    time = 5_000;
    expect(await store.get('/', false, render)).toEqual(page('page 2'));
  });

  it('renders once for everybody who asks at the same time', async () => {
    const pages = await Promise.all([1, 2, 3, 4].map(() => store.get('/', false, render)));

    expect(pages).toEqual(Array(4).fill(page('page 1')));
  });

  it('renders again for somebody who is signed in, and visitors get that page too', async () => {
    await store.get('/', false, render);

    expect(await store.get('/', true, render)).toEqual(page('page 2'));
    expect(await store.get('/', false, render)).toEqual(page('page 2'));
  });

  it('keeps neither errors nor more pages than allowed', async () => {
    await store.get('/missing', false, async () => page('not found', 404));
    expect(await store.get('/missing', false, render)).toEqual(page('page 1'));

    await store.get('/a', false, render);
    await store.get('/b', false, render);
    expect(await store.get('/missing', false, render)).toEqual(page('page 4'));
  });

  it('gives an older page, or none, while it has too much to do', async () => {
    await store.get('/', false, render);
    time = 30_000;
    void store.get('/x', false, never);
    void store.get('/y', false, never);

    expect(await store.get('/', true, render)).toEqual(page('page 1'));
    expect(await store.get('/z', false, render)).toBe('busy');
    time = 60_000;
    expect(await store.get('/', false, render)).toBe('busy');
  });

  it('goes on after a page that failed', async () => {
    const broken = async () => Promise.reject(new Error('broken'));
    for (let i = 0; i < 3; i++) {
      await expect(store.get('/', false, broken)).rejects.toThrow('broken');
    }

    expect(await store.get('/', false, render)).toEqual(page('page 1'));
  });
});
