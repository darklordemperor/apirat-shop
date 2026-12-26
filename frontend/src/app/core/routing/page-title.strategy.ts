import { inject, Injectable } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';

export const SITE_NAME = 'Apirat Shop';

/**
 * Adds the site name to the title of every route. A route without a title gets the default one back;
 * pages about one product or shop then set their own when it is loaded.
 */
@Injectable({ providedIn: 'root' })
export class PageTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);

  override updateTitle(snapshot: RouterStateSnapshot): void {
    const page = this.buildTitle(snapshot);
    this.title.setTitle(
      page ? `${page} — ${SITE_NAME}` : $localize`${SITE_NAME} — ช้อปหลายร้านในที่เดียว`,
    );
  }
}
