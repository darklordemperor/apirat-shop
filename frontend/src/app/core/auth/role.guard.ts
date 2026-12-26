import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { ShopPermission, ShopRole } from './auth.models';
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

/** For the owner of a shop, and for staff with the permission. Without one, only for the owner. */
export function requireShop(permission?: ShopPermission | 'ANY'): CanActivateFn {
  return async () => {
    const authStore = inject(AuthStore);
    const router = inject(Router);

    await authStore.ensureLoaded();
    await authStore.membershipLoaded();
    const allowed =
      authStore.isSeller() ||
      (permission === 'ANY' && authStore.worksForShop()) ||
      (permission !== undefined && permission !== 'ANY' && authStore.can(permission));
    return (
      allowed ||
      router.createUrlTree(['/unauthorized'], {
        queryParams: { required: authStore.worksForShop() ? 'SHOP_PERMISSION' : 'SELLER' },
      })
    );
  };
}
