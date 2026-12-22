import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { ShopRole } from './auth.models';
import { AuthStore } from './auth.store';

export function requireRole(requiredRole: ShopRole): CanActivateFn {
  return async () => {
    const authStore = inject(AuthStore);
    const router = inject(Router);

    await authStore.ensureLoaded();
    if (authStore.isAuthenticated() && authStore.hasRole(requiredRole)) {
      return true;
    }
    return router.createUrlTree(['/unauthorized'], {
      queryParams: { required: requiredRole },
    });
  };
}
