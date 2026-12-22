import { DOCUMENT, inject, Injectable, REQUEST_CONTEXT } from '@angular/core';
import { Meta } from '@angular/platform-browser';

const MAX_DESCRIPTION = 160;

export interface PageDescription {
  readonly title: string;
  readonly description: string;
  /** Starts with a slash; search engines use it in place of the same page with other parameters. */
  readonly path: string;
  readonly imageUrl?: string | null;
  readonly type?: 'website' | 'product';
}

/** What search engines and the previews of shared links show about a page. The page sets its own title. */
@Injectable({ providedIn: 'root' })
export class PageMeta {
  private readonly meta = inject(Meta);
  private readonly document = inject(DOCUMENT);
  /** From server.ts. Only the server renders for search engines, so the browser may use its own address. */
  private readonly origin =
    (inject(REQUEST_CONTEXT, { optional: true }) as { publicOrigin?: string } | null)
      ?.publicOrigin ?? this.document.location.origin;

  describe(page: PageDescription): void {
    const url = this.origin + page.path;
    const text = page.description.replace(/\s+/g, ' ').trim();
    const description =
      text.length > MAX_DESCRIPTION ? `${text.slice(0, MAX_DESCRIPTION - 1)}…` : text;

    this.meta.updateTag({ name: 'description', content: description });
    this.meta.updateTag({ property: 'og:site_name', content: 'Apirat Shop' });
    this.meta.updateTag({ property: 'og:locale', content: 'th_TH' });
    this.meta.updateTag({ property: 'og:type', content: page.type ?? 'website' });
    this.meta.updateTag({ property: 'og:title', content: page.title });
    this.meta.updateTag({ property: 'og:description', content: description });
    this.meta.updateTag({ property: 'og:url', content: url });
    if (page.imageUrl) {
      this.meta.updateTag({
        property: 'og:image',
        content: new URL(page.imageUrl, this.origin).href,
      });
    } else {
      this.meta.removeTag('property="og:image"');
    }
    this.meta.updateTag({
      name: 'twitter:card',
      content: page.imageUrl ? 'summary_large_image' : 'summary',
    });
    this.setCanonical(url);
  }

  private setCanonical(url: string): void {
    let link = this.document.head.querySelector<HTMLLinkElement>('link[rel="canonical"]');
    if (!link) {
      link = this.document.createElement('link');
      link.rel = 'canonical';
      this.document.head.appendChild(link);
    }
    link.href = url;
  }
}
