import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { ShopRole } from './auth.models';
import { AuthStore } from './auth.store';

/** One of the roles is enough. */
export function requireRole(...requiredRoles: [ShopRole, ...ShopRole[]]): CanActivateFn {
  return async () => {
    const authStore = inject(AuthStore);
    const router = inject(Router);

    await authStore.ensureLoaded();
    if (authStore.isAuthenticated() && requiredRoles.some((role) => authStore.hasRole(role))) {
      return true;
    }
    return router.createUrlTree(['/unauthorized'], {
      queryParams: { required: requiredRoles[0] },
    });
  };
}
