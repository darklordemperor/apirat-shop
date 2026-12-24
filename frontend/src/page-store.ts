/** What the server answers for one address, before every visitor gets a nonce of their own. */
export interface RenderedPage {
  readonly status: number;
  readonly headers: Readonly<Record<string, string>>;
  readonly html: string;
}

interface Options {
  /** How long visitors may get the same page. */
  readonly keepMs: number;
  /** How long a page is still better than none while the server has too much to do. */
  readonly keepWhenBusyMs: number;
  readonly maxPages: number;
  readonly maxRendering: number;
  readonly now?: () => number;
}

/**
 * Rendering a page takes far more work than anything else on this server. Pages look the same for everybody, because
 * the server renders them without a login, so visitors who come at the same time share one.
 */
export class PageStore {
  private readonly pages = new Map<string, { readonly page: RenderedPage; readonly at: number }>();
  private readonly shared = new Map<string, Promise<RenderedPage | null>>();
  private readonly now: () => number;
  private rendering = 0;

  constructor(private readonly options: Options) {
    this.now = options.now ?? Date.now;
  }

  /**
   * @param fresh renders again, for somebody who may just have changed what the page shows
   * @returns `busy` when nothing is kept and too many pages are being rendered already
   */
  async get(
    address: string,
    fresh: boolean,
    render: () => Promise<RenderedPage | null>,
  ): Promise<RenderedPage | null | 'busy'> {
    const kept = this.pages.get(address);
    const age = kept ? this.now() - kept.at : Infinity;
    if (kept && !fresh && age < this.options.keepMs) {
      return kept.page;
    }
    const shared = this.shared.get(address);
    if (shared && !fresh) {
      return shared;
    }
    if (this.rendering >= this.options.maxRendering) {
      return kept && age < this.options.keepWhenBusyMs ? kept.page : 'busy';
    }
    const page = this.renderAndKeep(address, render);
    if (!fresh) {
      this.shared.set(address, page);
    }
    try {
      return await page;
    } finally {
      if (!fresh) {
        this.shared.delete(address);
      }
    }
  }

  private async renderAndKeep(
    address: string,
    render: () => Promise<RenderedPage | null>,
  ): Promise<RenderedPage | null> {
    const at = this.now();
    this.rendering++;
    try {
      const page = await render();
      if (page?.status === 200) {
        // Also moves it to the end: the first one is the one that is missed the least
        this.pages.delete(address);
        this.pages.set(address, { page, at });
        if (this.pages.size > this.options.maxPages) {
          this.pages.delete(this.pages.keys().next().value!);
        }
      }
      return page;
    } finally {
      this.rendering--;
    }
  }
}
