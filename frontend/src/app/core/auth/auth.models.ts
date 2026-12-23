export type ShopRole = 'CUSTOMER' | 'SELLER' | 'ADMIN';

/** What staff of a shop may do there. The owner may do all of it. */
export type ShopPermission = 'PRODUCTS' | 'ORDERS' | 'CHAT' | 'COUPONS' | 'REPORTS';

/** A shop that somebody works for, or was invited by while `accepted` is false. */
export interface StaffMembership {
  readonly id: string;
  readonly shopName: string;
  readonly ownerName: string;
  readonly permissions: readonly ShopPermission[];
  readonly accepted: boolean;
}

export interface SessionUser {
  readonly id: string;
  readonly username: string;
  readonly email: string | null;
  readonly displayName: string;
  readonly roles: readonly ShopRole[];
}

export interface AuthSessionResponse {
  readonly authenticated: boolean;
  readonly user: SessionUser | null;
}
