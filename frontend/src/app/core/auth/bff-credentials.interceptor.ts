import { HttpInterceptorFn } from '@angular/common/http';

export const bffCredentialsInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.url.startsWith('/api/')) {
    return next(req.clone({ withCredentials: true }));
  }
  return next(req);
};
