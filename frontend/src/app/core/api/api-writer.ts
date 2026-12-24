import { HttpClient } from '@angular/common/http';
import { inject } from '@angular/core';
import { firstValueFrom, Observable, switchMap } from 'rxjs';

/** State-changing calls to the BFF. */
export abstract class ApiWriter {
  protected readonly http = inject(HttpClient);

  protected setPicture(
    url: string,
    picture: Blob | null,
    params: Record<string, string> = {},
  ): Promise<unknown> {
    return this.send(() =>
      picture
        ? this.http.put(url, picture, { params, headers: { 'Content-Type': picture.type } })
        : this.http.delete(url, { params }),
    );
  }

  /** The gateway only issues the XSRF-TOKEN cookie on request, so ask for it before every write. */
  protected send<T>(request: () => Observable<T>): Promise<T> {
    return firstValueFrom(this.http.get('/api/v1/auth/csrf').pipe(switchMap(request)));
  }
}
