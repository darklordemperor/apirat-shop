import { HttpInterceptorFn } from '@angular/common/http';

/**
 * Public catalog reads go without credentials: Angular never reuses a credentialed SSR response in
 * the browser, so adding them would make every product page fetch its data twice.
 */
const PUBLIC_CATALOG_READ = /^\/api\/v1\/(products|categories|shops)(\/|\?|$)/;

export const bffCredentialsInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.method === 'GET' && PUBLIC_CATALOG_READ.test(req.url)) {
    return next(req);
  }
  if (req.url.startsWith('/api/')) {
    return next(req.clone({ withCredentials: true }));
  }
  return next(req);
};
