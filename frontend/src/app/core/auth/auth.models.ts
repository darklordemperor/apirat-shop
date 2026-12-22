export type ShopRole = 'CUSTOMER' | 'SELLER' | 'ADMIN';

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
